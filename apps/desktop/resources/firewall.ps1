# GhostVPN kill switch for Windows.
# Turns the outbound firewall default to Block, after allowing WireGuard itself,
# the tunnel adapter, DHCP, and loopback. -Disable puts the old policy back.
#
# If the PC is stuck offline, open PowerShell as Administrator and run:
#   & "$env:ProgramFiles\GhostVPN\resources\firewall.ps1" -Disable

param(
  [switch]$Enable,
  [switch]$Disable,
  [string]$EndpointHost = "",
  [int]$EndpointPort = 51820,
  [string]$TunnelAlias = "ghostvpn",
  [string]$WireGuardExe = "$env:ProgramFiles\GhostVPN\resources\wireguard\wireguard.exe"
)

$ErrorActionPreference = "Stop"
$Root = Join-Path $env:ProgramData "GhostVPN"
$Backup = Join-Path $Root "firewall-backup.json"
New-Item -ItemType Directory -Force -Path $Root | Out-Null

function Remove-GhostRules {
  Get-NetFirewallRule -DisplayName "GhostVPN *" -ErrorAction SilentlyContinue | Remove-NetFirewallRule
}

function Ensure-AllowRule {
  param(
    [Parameter(Mandatory = $true)][string]$Name,
    [hashtable]$Extra
  )
  $existing = Get-NetFirewallRule -DisplayName $Name -ErrorAction SilentlyContinue
  if ($existing) { return }
  $base = @{
    DisplayName = $Name
    Direction   = "Outbound"
    Action      = "Allow"
    Profile     = "Any"
  }
  New-NetFirewallRule @base @Extra | Out-Null
}

if ($Disable) {
  if (Test-Path $Backup) {
    $saved = Get-Content $Backup -Raw | ConvertFrom-Json
    foreach ($profile in $saved.profiles) {
      Set-NetFirewallProfile -Name $profile.name -DefaultOutboundAction $profile.outbound
    }
    Remove-Item $Backup -Force
  } else {
    Set-NetFirewallProfile -Profile Domain, Private, Public -DefaultOutboundAction Allow
  }
  Remove-GhostRules
  exit 0
}

if (-not $Enable) {
  Write-Error "Pass -Enable or -Disable."
  exit 2
}

Ensure-AllowRule -Name "GhostVPN Allow Loopback" -Extra @{ RemoteAddress = "127.0.0.1" }
Ensure-AllowRule -Name "GhostVPN Allow Loopback v6" -Extra @{ RemoteAddress = "::1" }
Ensure-AllowRule -Name "GhostVPN Allow DHCP" -Extra @{ Protocol = "UDP"; LocalPort = "68"; RemotePort = "67" }

if (Test-Path $WireGuardExe) {
  Ensure-AllowRule -Name "GhostVPN Allow WireGuard" -Extra @{ Program = $WireGuardExe }
}

if ($EndpointHost) {
  $remote = $EndpointHost
  if ($EndpointHost -notmatch '^\d{1,3}(\.\d{1,3}){3}$') {
    try {
      $resolved = Resolve-DnsName -Name $EndpointHost -Type A -ErrorAction Stop | Select-Object -First 1 -ExpandProperty IPAddress
      if ($resolved) { $remote = $resolved }
    } catch {
      $remote = ""
    }
  }
  if ($remote) {
    Ensure-AllowRule -Name "GhostVPN Allow Endpoint" -Extra @{
      Protocol      = "UDP"
      RemotePort    = "$EndpointPort"
      RemoteAddress = $remote
    }
  }
}

Ensure-AllowRule -Name "GhostVPN Allow Tunnel" -Extra @{ InterfaceAlias = $TunnelAlias }

if (-not (Test-Path $Backup)) {
  $profiles = Get-NetFirewallProfile | ForEach-Object {
    [pscustomobject]@{ name = $_.Name; outbound = $_.DefaultOutboundAction.ToString() }
  }
  @{ profiles = $profiles } | ConvertTo-Json | Set-Content -Path $Backup -Encoding utf8
}

Set-NetFirewallProfile -Profile Domain, Private, Public -DefaultOutboundAction Block
exit 0
