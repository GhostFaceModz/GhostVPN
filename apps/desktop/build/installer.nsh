; GhostVPN installer hooks.
;
; Goals: exactly one GhostVPN on the PC, whatever was installed before, and
; never touch the user's data (%APPDATA%\ghostvpn-desktop: device keys, tunnel config,
; enrolment) or the WireGuard tunnel configuration.
;
; History: GhostVPN 1.0 to 1.3.1 installed per-user (%LOCALAPPDATA%\Programs\GhostVPN)
; and some builds also shipped an MSI. 1.3.2 and later install per-machine.
; electron-builder already runs the old per-user uninstaller when it finds one;
; the hooks below sweep up anything that is left behind.

; Silently remove any GhostVPN that was installed with an MSI (separate product code).
!macro ghostMsiSweep ROOT ID
  StrCpy $R8 0
  ghostMsiLoop_${ID}:
    EnumRegKey $R9 ${ROOT} "Software\Microsoft\Windows\CurrentVersion\Uninstall" $R8
    StrCmp $R9 "" ghostMsiDone_${ID}
    IntOp $R8 $R8 + 1
    StrCpy $R5 $R9 1
    StrCmp $R5 "{" 0 ghostMsiLoop_${ID}
    ReadRegStr $R7 ${ROOT} "Software\Microsoft\Windows\CurrentVersion\Uninstall\$R9" "DisplayName"
    StrCmp $R7 "GhostVPN" 0 ghostMsiLoop_${ID}
    ReadRegDWORD $R6 ${ROOT} "Software\Microsoft\Windows\CurrentVersion\Uninstall\$R9" "WindowsInstaller"
    IntCmp $R6 1 0 ghostMsiLoop_${ID} 0
    nsExec::Exec '"$SYSDIR\msiexec.exe" /x "$R9" /qn /norestart'
    Pop $R6
    Goto ghostMsiLoop_${ID}
  ghostMsiDone_${ID}:
!macroend

!macro customInit
  ; Stop the tunnel service left by a running/previous GhostVPN so files can be replaced.
  nsExec::Exec 'sc stop WireGuardTunnel$$ghostvpn'
  Pop $R0
  SetRegView 64
  !insertmacro ghostMsiSweep HKLM a
  !insertmacro ghostMsiSweep HKCU b
  SetRegView 32
  !insertmacro ghostMsiSweep HKLM c
  SetRegView 64
!macroend

!macro customInstall
  ; Tunnel service is recreated by the app on connect.
  nsExec::Exec 'sc stop WireGuardTunnel$$ghostvpn'
  Pop $R0

  ; Leftover per-user install from GhostVPN 1.0 to 1.3.1: remove its files, shortcuts and
  ; uninstall entry. App files only; user data lives in %APPDATA%\ghostvpn-desktop and is kept.
  ; ($LOCALAPPDATA reads as C:\ProgramData in the all-users context, so switch first.)
  SetShellVarContext current
  StrCpy $R1 "$LOCALAPPDATA\Programs\GhostVPN"
  ${If} ${FileExists} "$R1\GhostVPN.exe"
  ${AndIf} "$R1" != "$INSTDIR"
    RMDir /r "$R1"
    DeleteRegKey HKCU "${UNINSTALL_REGISTRY_KEY}"
    DeleteRegKey HKCU "${INSTALL_REGISTRY_KEY}"
  ${EndIf}

  ; One Start Menu entry and one Desktop icon: drop per-user copies of the shortcut
  ; now that the per-machine ones exist.
  ${If} $installMode == "all"
    Delete "$DESKTOP\GhostVPN.lnk"
    Delete "$SMPROGRAMS\GhostVPN.lnk"
    RMDir /r "$SMPROGRAMS\GhostVPN"
    SetShellVarContext all
  ${EndIf}
!macroend

; Uninstall: remove the tunnel service GhostVPN created. User data is kept.
!macro customUnInstall
  nsExec::Exec '"$INSTDIR\resources\wireguard\wireguard.exe" /uninstalltunnelservice ghostvpn'
  Pop $R0
  nsExec::Exec 'sc stop WireGuardTunnel$$ghostvpn'
  Pop $R0
  nsExec::Exec 'sc delete WireGuardTunnel$$ghostvpn'
  Pop $R0
!macroend
