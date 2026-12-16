# Run as Administrator: allow inbound TCP 8000 for the bootstrap HTTP service.
# Right-click this file -> "Run with PowerShell as Administrator".
New-NetFirewallRule -DisplayName 'Cluster Bootstrap HTTP 8000' -Direction Inbound -LocalPort 8000 -Protocol TCP -Action Allow -Profile Any -ErrorAction SilentlyContinue
Write-Host 'Done. Inbound TCP 8000 is allowed.'
