output "env" {
  description = "Environment this root module manages."
  value       = var.env
}

output "firebase_web_config" {
  description = "Public Firebase web config for the website (written to web/public/firebase-config.json by web.yml)."
  value = {
    apiKey            = data.google_firebase_web_app_config.site.api_key
    authDomain        = data.google_firebase_web_app_config.site.auth_domain
    projectId         = var.project_id
    storageBucket     = data.google_firebase_web_app_config.site.storage_bucket
    messagingSenderId = data.google_firebase_web_app_config.site.messaging_sender_id
    appId             = google_firebase_web_app.site.app_id
    functionsRegion   = var.region
    recaptchaSiteKey  = google_recaptcha_enterprise_key.web.name
  }
}

output "firebase_app_ids" {
  description = "Firebase app IDs per app (app, kids)."
  value       = { for k, a in google_firebase_android_app.app : k => a.app_id }
}

# Firebase's download lists every app of the project in each file, and every client entry carries all the Android API
# keys. The Google Services Gradle plugin uses the first key, so Vesper Kids was built with Vesper's key, which is
# restricted to Vesper's package: Google refused all its calls (403). Keep only the app's own client and own key.
locals {
  google_services = { for k, c in data.google_firebase_android_app_config.this : k => jsondecode(base64decode(c.config_file_contents)) }
}

output "google_services_json" {
  description = "google-services.json contents per app (app, kids). Write into app/ and kids/ for Firebase-enabled builds; never commit. Read with: terraform output -json google_services_json."
  value = {
    for k, config in local.google_services : k => jsonencode(merge(config, {
      client = [
        for client in config.client : merge(client, {
          # An app without SHA-1 fingerprints has no key of its own (ai.tf): leave its list as downloaded.
          api_key = try([{ current_key = google_apikeys_key.android[k].key_string }], client.api_key)
        }) if client.client_info.android_client_info.package_name == local.apps[k].package
      ]
    }))
  }
  sensitive = true
}

output "enabled_apis" {
  description = "Base APIs enabled on the project."
  value       = sort([for s in google_project_service.base : s.service])
}

output "welcome_email_service_account_unique_id" {
  description = "Numeric unique ID of the sendWelcomeEmail runtime service account. infra/aws trusts exactly this identity to assume its SES role (read through the remote state)."
  value       = google_service_account.function_runtime["sendWelcomeEmail"].unique_id
}
