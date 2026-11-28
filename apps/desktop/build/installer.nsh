; GhostVPN installs WireGuard's own wireguard.exe next to the app. Remove the
; tunnel service it creates when GhostVPN is installed over or uninstalled.
!macro customUnInstall
  nsExec::Exec '"$INSTDIR\resources\wireguard\wireguard.exe" /uninstalltunnelservice ghostvpn'
  nsExec::Exec 'sc stop WireGuardTunnel$$ghostvpn'
  nsExec::Exec 'sc delete WireGuardTunnel$$ghostvpn'
!macroend

!macro customInstall
  nsExec::Exec 'sc stop WireGuardTunnel$$ghostvpn'
!macroend
