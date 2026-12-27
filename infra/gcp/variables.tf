variable "project_id" {
  description = "The GCP project (created by infra/seed)."
  type        = string
}

variable "region" {
  description = "Default GCP region."
  type        = string
  default     = "europe-west1"
}

variable "env" {
  description = "Environment name, used in display names. There is one environment: prod."
  type        = string
  default     = "prod"
}

variable "sha1_fingerprints" {
  description = "SHA-1 certificate fingerprints (debug and release) per Android app (app, kids). Public values, not secrets."
  type        = map(list(string))
  default = {
    app  = []
    kids = []
  }
}

variable "register_sha1_on_firebase_apps" {
  description = "Register sha1_fingerprints on the Firebase Android apps (creates their Android OAuth clients, used by Google sign-in). A package + SHA-1 pair can only have an OAuth client in one project, so this stays off while a deleted project still holds it (up to 30 days after deletion). API key restrictions use sha1_fingerprints either way."
  type        = bool
  default     = true
}

variable "sha256_fingerprints" {
  description = "SHA-256 certificate fingerprints (debug and release) per Android app (app, kids). Public values, not secrets."
  type        = map(list(string))
  default = {
    app  = []
    kids = []
  }
}

variable "google_oauth_client_id" {
  description = "OAuth 2.0 web client ID for Google sign-in (created once by a maintainer; see docs/INFRASTRUCTURE.md). Empty leaves the Google provider disabled."
  type        = string
  default     = ""
}

variable "google_oauth_client_secret" {
  description = "Secret of the OAuth 2.0 web client. Pass it as TF_VAR_google_oauth_client_secret from a GitHub secret."
  type        = string
  default     = ""
  sensitive   = true
}

variable "billing_account" {
  description = "Billing account ID for the budget alert. Empty skips the budget."
  type        = string
  default     = ""
}

variable "budget_amount" {
  description = "Monthly budget (whole units of the billing account currency) that triggers alerts at 50%, 90% and 100%."
  type        = number
  default     = 20
}

variable "firestore_location" {
  description = "Firestore location (immutable after creation). A single region close to the users keeps latency and cost low."
  type        = string
  default     = "europe-west1"
}

variable "app_check_enforcement" {
  description = "App Check enforcement on Firestore: ENFORCED (requests without a valid token are rejected) or UNENFORCED (metrics only, for a rollout period)."
  type        = string
  default     = "ENFORCED"

  validation {
    condition     = contains(["ENFORCED", "UNENFORCED"], var.app_check_enforcement)
    error_message = "app_check_enforcement must be ENFORCED or UNENFORCED."
  }
}

variable "gemini_quota_overrides" {
  description = "Quota caps for the Gemini Developer API, for example [{metric=\"generativelanguage.googleapis.com/generate_content_requests\", unit=\"/min/project\", limit=60}]. The unit is the limit identifier without a leading 1/ or braces, for example /min/project. Look up metric and limit names with `gcloud alpha services quota list`. Empty applies none."
  type = list(object({
    metric = string
    unit   = string
    limit  = number
  }))
  default = []
}

variable "gemini_budget_amount" {
  description = "Monthly Gemini budget (whole units of the billing account currency) that triggers alerts at 50%, 90% and 100%."
  type        = number
  default     = 5
}

variable "gemini_billing_services" {
  description = "Billing service IDs the Gemini budget covers (Generative Language API, Vertex AI)."
  type        = list(string)
  default     = ["services/AEFD-7695-64FA", "services/C7E2-9256-1C43"]
}

variable "app_check_debug_tokens" {
  description = "App Check debug tokens (UUIDs) for debug and CI builds, per app and name, for example {\"app\":{\"ci\":\"<uuid>\"},\"kids\":{}}. Pass as TF_VAR_app_check_debug_tokens from a GitHub secret; never commit."
  type        = map(map(string))
  default     = {}
  sensitive   = true

  validation {
    condition     = alltrue([for app in keys(var.app_check_debug_tokens) : contains(["app", "kids"], app)])
    error_message = "app_check_debug_tokens keys must be app or kids."
  }
}

variable "app_check_dev_debug_tokens" {
  description = "App Check debug tokens of the phones running Dev builds, for example {\"app-dev\":{\"phone1\":\"<uuid>\"},\"kids-dev\":{}}. Pass as TF_VAR_app_check_dev_debug_tokens from the APP_CHECK_DEV_DEBUG_TOKENS secret; never commit."
  type        = map(map(string))
  default     = {}
  sensitive   = true

  validation {
    condition     = alltrue([for app in keys(var.app_check_dev_debug_tokens) : contains(["app-dev", "kids-dev"], app)])
    error_message = "app_check_dev_debug_tokens keys must be app-dev or kids-dev."
  }
}

variable "alert_email" {
  description = "Email address that receives Cloud Monitoring alerts (function errors, FCM failures). Empty creates the policies without a notification channel."
  type        = string
  default     = ""
}

variable "function_error_threshold" {
  description = "Server errors (5xx) per function in 5 minutes above which the error-rate alert fires."
  type        = number
  default     = 5
}

variable "fcm_failure_threshold" {
  description = "Failed FCM push batches in 15 minutes above which the FCM alert fires."
  type        = number
  default     = 2
}

variable "web_hostname" {
  description = "Hostname of the website (infra/cloudflare); allowed to sign in with the Firebase web SDK."
  type        = string
  default     = "vesper.dculus.com"
}

variable "aws_account_id" {
  description = "AWS account that holds SES (infra/aws). Public value."
  type        = string
}

variable "aws_region" {
  description = "AWS region of the SES identity (infra/aws)."
  type        = string
  default     = "ap-south-1"
}

variable "aws_web_identity_audience" {
  description = "Audience of the Google ID token that sendWelcomeEmail exchanges for AWS credentials. Must match infra/aws (web_identity_audience)."
  type        = string
  default     = "vesper-ses-sender"
}

variable "mail_from" {
  description = "Sender address of the welcome email. Its domain must be a verified SES identity (infra/aws)."
  type        = string
  default     = "hello@mail.vesper.dculus.com"
}

variable "min_version_codes" {
  description = "Oldest supported versionCode per applicationId (0 = force nothing). Older installs must update."
  type        = map(number)
}
