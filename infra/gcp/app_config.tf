# The oldest version of each app that may still be used (core/update). Raising a number forces older installs to update
# through Play; 0 forces nothing. Only forces once Play offers a version at or above it. See docs/RELEASING.md.
resource "google_firestore_document" "app_config" {
  for_each = var.min_version_codes

  project     = var.project_id
  database    = google_firestore_database.default.name
  collection  = "appConfig"
  document_id = each.key
  fields      = jsonencode({ minVersionCode = { integerValue = tostring(each.value) } })
}
