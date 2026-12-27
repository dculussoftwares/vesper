# Cloud Functions (2nd gen), deployed by Terraform only. Never `firebase deploy`.
#
# Pipeline: the infra workflow runs `npm ci && npm run build` in firebase/functions, which writes one folder per
# function (dist/<name>/index.js + package.json). Terraform zips each folder, uploads it under a content-hashed name and
# points that function at it. A change to one function's code changes only its zip, so only that function is redeployed.
#
# Adding a function: export it from firebase/functions/src/functions/<name>.ts and add it to local.functions below.

locals {
  functions_apis = [
    "cloudfunctions.googleapis.com",
    "cloudbuild.googleapis.com",
    "run.googleapis.com",
    "eventarc.googleapis.com",
    "artifactregistry.googleapis.com",
    "fcm.googleapis.com",            # Firebase Cloud Messaging API (push to the parent app)
    "cloudscheduler.googleapis.com", # the hourly offline sweep
  ]

  # kind "callable": an HTTPS callable. Cloud Run's invoker is public because the Functions framework checks App Check and
  # sign-in itself (see secureCallable).
  # kind "firestore_created": an Eventarc trigger on a Firestore document path (`document`, with {wildcards}). It gets no
  # public invoker: only its own service account may call it.
  # kind "firestore_updated": the same, for changes to a document.
  # kind "scheduled": an HTTPS function that only Cloud Scheduler may call, on `schedule` (cron, UTC).
  # roles: project roles for the function's own runtime service account, on top of logging.
  functions = {
    # Deletes the signed-in parent's data and Auth user.
    deleteAccount = {
      kind  = "callable"
      roles = ["roles/datastore.user", "roles/firebaseauth.admin"] # Firestore deletes, Auth user deletion
    }
    # Pairing handshake: claimLinkToken (parent) and approveLink (child) write across the two accounts.
    claimLinkToken = {
      kind  = "callable"
      roles = ["roles/datastore.user", "roles/firebaseappcheck.tokenVerifier"] # link token transaction, rate-limit counters, App Check token consumption
    }
    approveLink = {
      kind  = "callable"
      roles = ["roles/datastore.user", "roles/firebaseappcheck.tokenVerifier"] # creates the device document in the parent's tree, App Check token consumption
    }
    # Unlinks a child's phone for the parent or the child: recursive delete of the device subtree.
    unlinkDevice = {
      kind  = "callable"
      roles = ["roles/datastore.user", local.fcm_send_role] # Firestore reads and deletes, rate-limit counters, push to the parent
    }
    # Pushes a child's request for more time to the parent's phones. Its own service account has Firestore
    # access (device name, FCM tokens) and FCM send, nothing else.
    notifyParent = {
      kind     = "firestore_created"
      document = "users/{uid}/devices/{deviceId}/requests/{reqId}"
      roles    = ["roles/datastore.user", local.fcm_send_role]
    }
    # Pushes a child's lost-permission alert to the parent's phones. Same access as notifyParent.
    notifyParentAlert = {
      kind     = "firestore_created"
      document = "users/{uid}/devices/{deviceId}/alerts/{alertId}"
      roles    = ["roles/datastore.user", local.fcm_send_role]
    }
    # Tells the parent a lost permission is back on. Same access as notifyParent.
    notifyParentResolved = {
      kind     = "firestore_updated"
      document = "users/{uid}/devices/{deviceId}/alerts/{alertId}"
      roles    = ["roles/datastore.user", local.fcm_send_role]
    }
    # Hourly: tells the parent about a child's phone that has not reported for a day.
    notifyOffline = {
      kind     = "scheduled"
      schedule = "7 * * * *"
      roles    = ["roles/datastore.user", local.fcm_send_role]
    }
    # Welcome email on the first sign-up (email or Google): fires when the app creates the parent's profile. The
    # recipient is the Auth account's own address (read-only Auth access), never the client-written profile field.
    # It signs in to AWS (SES) with its own Google identity, see infra/aws.
    sendWelcomeEmail = {
      kind     = "firestore_created"
      document = "users/{uid}"
      roles    = ["roles/firebaseauth.viewer"]
      env = {
        AWS_ROLE_ARN              = "arn:aws:iam::${var.aws_account_id}:role/vesper-welcome-email-sender"
        AWS_REGION_SES            = var.aws_region
        AWS_WEB_IDENTITY_AUDIENCE = var.aws_web_identity_audience
        MAIL_FROM                 = var.mail_from
        SES_CONFIGURATION_SET     = "vesper"
      }
    }
  }

  # Sends FCM messages (cloudmessaging.messages.create) through the HTTP v1 API.
  fcm_send_role = "roles/firebasecloudmessaging.admin"

  firestore_event_types = {
    firestore_created = "google.cloud.firestore.document.v1.created"
    firestore_updated = "google.cloud.firestore.document.v1.updated"
  }

  event_functions     = { for name, f in local.functions : name => f if contains(keys(local.firestore_event_types), f.kind) }
  scheduled_functions = { for name, f in local.functions : name => f if f.kind == "scheduled" }

  function_runtime_roles = {
    for pair in flatten([
      for name, f in local.functions : [
        for role in distinct(concat(["roles/logging.logWriter"], f.roles, contains(keys(local.firestore_event_types), f.kind) ? ["roles/eventarc.eventReceiver"] : [])) : { key = "${name}/${role}", name = name, role = role }
      ]
    ]) : pair.key => pair
  }
}

resource "google_project_service" "functions" {
  for_each = toset(local.functions_apis)

  project            = var.project_id
  service            = each.value
  disable_on_destroy = false

  depends_on = [google_project_service.base]
}

# Zips of the function sources. Private; versions older than 30 days are deleted.
resource "google_storage_bucket" "functions_source" {
  project                     = var.project_id
  name                        = "${var.project_id}-functions-source"
  location                    = var.region
  uniform_bucket_level_access = true
  public_access_prevention    = "enforced"

  lifecycle_rule {
    condition {
      age = 30
    }
    action {
      type = "Delete"
    }
  }

  depends_on = [google_project_service.functions]
}

# Container images of the functions. Cloud Functions creates this repository itself on the first deploy, so it is
# imported; a new project needs one function deploy before this import can work.
import {
  to = google_artifact_registry_repository.function_images
  id = "projects/${var.project_id}/locations/${var.region}/repositories/gcf-artifacts"
}

# Old images are only billed storage (0.5 GB is free): keep the newest of each function, delete the rest. Cloud Run keeps
# its own copy of the image it serves.
resource "google_artifact_registry_repository" "function_images" {
  project       = var.project_id
  location      = var.region
  repository_id = "gcf-artifacts"
  format        = "DOCKER"
  description   = "This repository is created and used by Cloud Functions for storing function docker images."

  cleanup_policy_dry_run = false

  cleanup_policies {
    id     = "delete-old"
    action = "DELETE"
    condition {
      tag_state  = "ANY"
      older_than = "86400s" # 1 day
    }
  }

  cleanup_policies {
    id     = "keep-newest"
    action = "KEEP"
    most_recent_versions {
      keep_count = 1
    }
  }

  depends_on = [google_project_service.functions]
}

# One runtime service account per function, with only the roles it needs.
resource "google_service_account" "function_runtime" {
  for_each = local.functions

  project      = var.project_id
  account_id   = "fn-${replace(lower(each.key), "_", "-")}"
  display_name = "Function ${each.key} (runtime)"
}

resource "google_project_iam_member" "function_runtime" {
  for_each = local.function_runtime_roles

  project = var.project_id
  role    = each.value.role
  member  = "serviceAccount:${google_service_account.function_runtime[each.value.name].email}"
}

# Cloud Build runs as this account instead of the default compute service account.
resource "google_service_account" "functions_build" {
  project      = var.project_id
  account_id   = "functions-build"
  display_name = "Cloud Functions builds"
}

resource "google_project_iam_member" "functions_build" {
  project = var.project_id
  role    = "roles/cloudbuild.builds.builder"
  member  = "serviceAccount:${google_service_account.functions_build.email}"
}

data "archive_file" "function" {
  for_each = local.functions

  type        = "zip"
  source_dir  = "${path.module}/../../firebase/functions/dist/${each.key}"
  output_path = "${path.module}/.build/${each.key}.zip"
}

resource "google_storage_bucket_object" "function_source" {
  for_each = local.functions

  bucket = google_storage_bucket.functions_source.name
  name   = "${each.key}/${data.archive_file.function[each.key].output_md5}.zip"
  source = data.archive_file.function[each.key].output_path
}

resource "google_cloudfunctions2_function" "function" {
  for_each = local.functions

  project     = var.project_id
  name        = each.key
  location    = var.region
  description = "Vesper ${each.key} (${var.env})"

  build_config {
    runtime         = "nodejs22"
    entry_point     = each.key
    service_account = google_service_account.functions_build.id

    # The platform builds event triggers with the legacy "event" signature, which hands the handler the raw protobuf
    # body instead of a CloudEvent (no document path, no params). Firebase's SDK needs "cloudevent".
    environment_variables = contains(keys(local.firestore_event_types), each.value.kind) ? { GOOGLE_FUNCTION_SIGNATURE_TYPE = "cloudevent" } : {}

    source {
      storage_source {
        bucket = google_storage_bucket.functions_source.name
        object = google_storage_bucket_object.function_source[each.key].name
      }
    }
  }

  service_config {
    service_account_email            = google_service_account.function_runtime[each.key].email
    available_memory                 = "256M"
    environment_variables            = try(each.value.env, {})
    timeout_seconds                  = 60
    min_instance_count               = 0
    max_instance_count               = 10
    ingress_settings                 = "ALLOW_ALL"
    all_traffic_on_latest_revision   = true
    max_instance_request_concurrency = 1
  }

  # Event-triggered functions: Firestore document created or updated. Delivered by Eventarc as the function's own service account.
  dynamic "event_trigger" {
    for_each = contains(keys(local.firestore_event_types), each.value.kind) ? [each.value] : []

    content {
      trigger_region        = var.firestore_location # must match the database's location
      event_type            = local.firestore_event_types[event_trigger.value.kind]
      retry_policy          = "RETRY_POLICY_DO_NOT_RETRY"
      service_account_email = google_service_account.function_runtime[each.key].email

      event_filters {
        attribute = "database"
        value     = google_firestore_database.default.name
      }
      event_filters {
        attribute = "document"
        value     = event_trigger.value.document
        operator  = "match-path-pattern"
      }
    }
  }

  depends_on = [
    google_project_service.functions,
    google_project_iam_member.function_runtime,
    google_project_iam_member.functions_build,
  ]
}

# Callables: anyone can reach the Cloud Run service; the framework rejects calls without a valid App Check token and
# ID token (enforceAppCheck, secureCallable). Event-triggered functions must not be given this binding.
resource "google_cloud_run_v2_service_iam_member" "callable_invoker" {
  for_each = { for name, f in local.functions : name => f if f.kind == "callable" }

  project  = var.project_id
  location = var.region
  name     = google_cloudfunctions2_function.function[each.key].service_config[0].service
  role     = "roles/run.invoker"
  member   = "allUsers"
}

# Event triggers: Eventarc calls the Cloud Run service as the function's own service account, and nobody else.
resource "google_cloud_run_v2_service_iam_member" "event_invoker" {
  for_each = local.event_functions

  project  = var.project_id
  location = var.region
  name     = google_cloudfunctions2_function.function[each.key].service_config[0].service
  role     = "roles/run.invoker"
  member   = "serviceAccount:${google_service_account.function_runtime[each.key].email}"
}

# Scheduled functions: Cloud Scheduler calls them as the function's own service account, and nobody else.
resource "google_cloud_run_v2_service_iam_member" "scheduled_invoker" {
  for_each = local.scheduled_functions

  project  = var.project_id
  location = var.region
  name     = google_cloudfunctions2_function.function[each.key].service_config[0].service
  role     = "roles/run.invoker"
  member   = "serviceAccount:${google_service_account.function_runtime[each.key].email}"
}

resource "google_cloud_scheduler_job" "function" {
  for_each = local.scheduled_functions

  project     = var.project_id
  region      = var.region
  name        = each.key
  description = "Runs the ${each.key} function"
  schedule    = each.value.schedule
  time_zone   = "Etc/UTC"

  http_target {
    http_method = "POST"
    uri         = google_cloudfunctions2_function.function[each.key].service_config[0].uri

    oidc_token {
      service_account_email = google_service_account.function_runtime[each.key].email
      audience              = google_cloudfunctions2_function.function[each.key].service_config[0].uri
    }
  }

  depends_on = [google_project_service.functions, google_cloud_run_v2_service_iam_member.scheduled_invoker]
}

# The offline sweep asks for `lastSeen` across every parent's devices, which needs the collection-group index.
resource "google_firestore_field" "device_last_seen" {
  project    = var.project_id
  database   = google_firestore_database.default.name
  collection = "devices"
  field      = "lastSeen"

  index_config {
    indexes {
      order = "ASCENDING"
    }
    indexes {
      order = "DESCENDING"
    }
    indexes {
      array_config = "CONTAINS"
    }
    indexes {
      order       = "ASCENDING"
      query_scope = "COLLECTION_GROUP"
    }
  }
}

# Rate-limit counters (rateLimits/{action}_{uid}) expire after two windows.
resource "google_firestore_field" "rate_limit_ttl" {
  project    = var.project_id
  database   = google_firestore_database.default.name
  collection = "rateLimits"
  field      = "expireAt"

  ttl_config {}

  index_config {}
}
