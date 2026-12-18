# Repository settings, the branch ruleset for `main` and the `prod` and `release` environments.
#
# Needs a credential with Repository -> Administration: the apply job mints a GitHub App token for it
# (docs/INFRASTRUCTURE.md). Plans only read, so GITHUB_TOKEN is enough there.

import {
  to = github_repository.this
  id = var.repository
}

resource "github_repository" "this" {
  name         = var.repository
  description  = var.repository_description
  topics       = var.repository_topics
  visibility   = "public"
  has_issues   = true
  has_projects = true
  has_wiki     = true

  # Squash only, delete the branch on merge, allow auto-merge.
  allow_squash_merge     = true
  allow_merge_commit     = false
  allow_rebase_merge     = false
  allow_auto_merge       = true
  delete_branch_on_merge = true

  squash_merge_commit_title   = "PR_TITLE"
  squash_merge_commit_message = "PR_BODY"

  archive_on_destroy = true

  # Secret scanning and push protection (free on public repositories).
  security_and_analysis {
    secret_scanning {
      status = "enabled"
    }
    secret_scanning_push_protection {
      status = "enabled"
    }
  }

  lifecycle {
    prevent_destroy = true
  }
}

# Dependabot alerts.
resource "github_repository_vulnerability_alerts" "this" {
  repository = github_repository.this.name
  enabled    = true
}

resource "github_repository_ruleset" "main" {
  name        = "main"
  repository  = github_repository.this.name
  target      = "branch"
  enforcement = "active"

  conditions {
    ref_name {
      include = ["~DEFAULT_BRANCH"]
      exclude = []
    }
  }

  # Org admins may push straight to main (and merge PRs without waiting for checks). Everyone else needs a PR.
  # Force pushes and deleting main stay blocked for everyone (ruleset main_protect, no bypass).
  bypass_actors {
    actor_id    = 0 # OrganizationAdmin (GitHub stores 0 for this actor type)
    actor_type  = "OrganizationAdmin"
    bypass_mode = "always"
  }

  rules {
    required_linear_history = true

    pull_request {
      required_approving_review_count   = var.required_approvals
      dismiss_stale_reviews_on_push     = true
      required_review_thread_resolution = true
      require_code_owner_review         = false
      require_last_push_approval        = false
    }

    required_status_checks {
      strict_required_status_checks_policy = false

      dynamic "required_check" {
        for_each = var.required_status_checks
        content {
          context = required_check.value
        }
      }
    }
  }
}

# No force pushes and no deletion of main, for everyone (no bypass).
resource "github_repository_ruleset" "main_protect" {
  name        = "main-protect"
  repository  = github_repository.this.name
  target      = "branch"
  enforcement = "active"

  conditions {
    ref_name {
      include = ["~DEFAULT_BRANCH"]
      exclude = []
    }
  }

  rules {
    deletion         = true
    non_fast_forward = true
  }
}

# The environment infra applies run in. GCP only lets jobs in this environment use the deploy identity
# (infra/seed, wif_deploy), and the environment only accepts the main branch. No approval step: merging is the approval.
resource "github_repository_environment" "prod" {
  repository  = github_repository.this.name
  environment = "prod"

  deployment_branch_policy {
    protected_branches     = false
    custom_branch_policies = true
  }
}

resource "github_repository_environment_deployment_policy" "prod_main" {
  repository     = github_repository.this.name
  environment    = github_repository_environment.prod.environment
  branch_pattern = "main"
}

# The environment the release workflow (.github/workflows/release.yml) runs in. It holds the signing secrets
# (UPLOAD_KEYSTORE_BASE64, UPLOAD_KEYSTORE_PASSWORD, UPLOAD_KEY_ALIAS, UPLOAD_KEY_PASSWORD), added by hand in GitHub and
# never through Terraform, so they never reach state. Only `v*` tags may deploy here. No approval step: the workflow
# also refuses tags that are not on main. The Play upload logs in keylessly as play-publisher (infra/seed).
resource "github_repository_environment" "release" {
  repository  = github_repository.this.name
  environment = "release"

  deployment_branch_policy {
    protected_branches     = false
    custom_branch_policies = true
  }
}

resource "github_repository_environment_deployment_policy" "release_tags" {
  repository  = github_repository.this.name
  environment = github_repository_environment.release.environment
  tag_pattern = "v*"
}

# The environment the Dev build workflow (.github/workflows/dev-distribute.yml) runs in. It holds the Dev signing key
# and the tester list (DEV_KEYSTORE_BASE64, DEV_KEYSTORE_PASSWORD, DEV_TESTERS), added by hand in GitHub. Main only.
resource "github_repository_environment" "dev" {
  repository  = github_repository.this.name
  environment = "dev"

  deployment_branch_policy {
    protected_branches     = false
    custom_branch_policies = true
  }
}

resource "github_repository_environment_deployment_policy" "dev_main" {
  repository     = github_repository.this.name
  environment    = github_repository_environment.dev.environment
  branch_pattern = "main"
}

# Lumen (whats-touch) `release` environment: the Play upload job runs here and GCP only lets this environment impersonate
# play-publisher (infra/seed, wif_play_extra). Only `v*` tags. Signing secrets (SIGNING_KEY, ALIAS, KEY_STORE_PASSWORD,
# KEY_PASSWORD) are added by hand in GitHub, never through Terraform. Needs the apply credential to have Administration
# access on this repository too (docs/INFRASTRUCTURE.md); if it does not, create the environment by hand instead.
resource "github_repository_environment" "lumen_release" {
  repository  = var.lumen_repository
  environment = "release"

  deployment_branch_policy {
    protected_branches     = false
    custom_branch_policies = true
  }
}

resource "github_repository_environment_deployment_policy" "lumen_release_tags" {
  repository  = var.lumen_repository
  environment = github_repository_environment.lumen_release.environment
  tag_pattern = "v*"
}

# Lumen `prod` environment: the website deploy (whats-touch .github/workflows/web.yml) runs here and holds the Cloudflare
# edit token as the secret CLOUDFLARE_API_TOKEN (added by hand in GitHub, never through Terraform). Only the master branch.
resource "github_repository_environment" "lumen_prod" {
  repository  = var.lumen_repository
  environment = "prod"

  deployment_branch_policy {
    protected_branches     = false
    custom_branch_policies = true
  }
}

resource "github_repository_environment_deployment_policy" "lumen_prod_master" {
  repository     = var.lumen_repository
  environment    = github_repository_environment.lumen_prod.environment
  branch_pattern = "master"
}
