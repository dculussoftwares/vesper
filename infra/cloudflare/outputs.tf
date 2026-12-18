output "web_url" {
  description = "URL of the website."
  value       = "https://${cloudflare_workers_custom_domain.web.hostname}"
}

output "lumen_web_url" {
  description = "URL of the Lumen website."
  value       = "https://${cloudflare_workers_custom_domain.lumen_web.hostname}"
}
