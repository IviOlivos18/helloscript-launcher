; Instalador de Windows de helloscript. No pide permisos de administrador: así el launcher puede actualizarse solo.
Unicode true
!include MUI2.nsh
!include LogicLib.nsh
Name "HelloScript Launcher"
OutFile "${SALIDA}"
InstallDir "$LOCALAPPDATA\Programs\helloscript"
InstallDirRegKey HKCU "Software\helloscript" "Carpeta"
RequestExecutionLevel user
SetCompressor /SOLID lzma
!define MUI_ICON "${ICONO}"
!define MUI_UNICON "${ICONO}"
!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\helloscript.exe"
!define MUI_FINISHPAGE_RUN_TEXT "Abrir HelloScript Launcher"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "Spanish"
!insertmacro MUI_LANGUAGE "English"
!define QUITAR "Software\Microsoft\Windows\CurrentVersion\Uninstall\helloscript"
Section
  SetOutPath "$INSTDIR"
  File "/oname=helloscript.exe" "${LANZADOR}"
  File "/oname=helloscript.ico" "${ICONO}"
  WriteUninstaller "$INSTDIR\Desinstalar.exe"
  CreateShortcut "$SMPROGRAMS\HelloScript Launcher.lnk" "$INSTDIR\helloscript.exe" "" "$INSTDIR\helloscript.ico"
  CreateShortcut "$DESKTOP\HelloScript Launcher.lnk" "$INSTDIR\helloscript.exe" "" "$INSTDIR\helloscript.ico"
  WriteRegStr HKCU "Software\helloscript" "Carpeta" "$INSTDIR"
  WriteRegStr HKCU "${QUITAR}" "DisplayName" "HelloScript Launcher"
  WriteRegStr HKCU "${QUITAR}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${QUITAR}" "Publisher" "Ivi Olivos"
  WriteRegStr HKCU "${QUITAR}" "DisplayIcon" "$INSTDIR\helloscript.ico"
  WriteRegStr HKCU "${QUITAR}" "UninstallString" '"$INSTDIR\Desinstalar.exe"'
  WriteRegDWORD HKCU "${QUITAR}" "NoModify" 1
  WriteRegDWORD HKCU "${QUITAR}" "NoRepair" 1
SectionEnd
; Quita el launcher y los programas que instaló. La biblioteca, los ajustes y la música de la persona se quedan.
Section "Uninstall"
  Delete "$INSTDIR\helloscript.exe"
  Delete "$INSTDIR\helloscript.viejo"
  Delete "$INSTDIR\helloscript.ico"
  Delete "$INSTDIR\Desinstalar.exe"
  RMDir "$INSTDIR"
  Delete "$LOCALAPPDATA\helloscript\catalogo.json"
  RMDir /r "$LOCALAPPDATA\helloscript\apps"
  RMDir "$LOCALAPPDATA\helloscript"
  ; Si 404 Hz tiene su propio instalador, se queda.
  ReadRegStr $0 HKCU "Software\404Hz" "Carpeta"
  ${If} $0 == ""
    Delete "$LOCALAPPDATA\404hz-launcher\404Hz-*.exe"
    Delete "$LOCALAPPDATA\404hz-launcher\instalada.json"
    Delete "$LOCALAPPDATA\404hz-launcher\abierta.json"
    RMDir "$LOCALAPPDATA\404hz-launcher"
  ${EndIf}
  Delete "$SMPROGRAMS\HelloScript Launcher.lnk"
  Delete "$DESKTOP\HelloScript Launcher.lnk"
  DeleteRegKey HKCU "${QUITAR}"
  DeleteRegKey HKCU "Software\helloscript"
SectionEnd
