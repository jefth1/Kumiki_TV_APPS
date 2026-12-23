; Instalador de kumikiTV para Windows (Inno Setup 6).
; Uso: ISCC /DVersion="0.1.0 beta" /DArchivo="0.1.0-beta" /DNumero="0.1.0" kumikitv.iss

[Setup]
AppId={{7E0B4C55-93D2-4E0B-9A55-6B1F0C7D2A41}
AppName=kumikiTV
AppVersion={#Version}
AppVerName=kumikiTV {#Version}
AppPublisher=kumikiTV
AppPublisherURL=https://github.com/jefth1/Kumiki_TV_APPS
VersionInfoVersion={#Numero}
; Se instala para el usuario actual: no pide permiso de administrador.
PrivilegesRequired=lowest
DefaultDirName={autopf}\kumikiTV
DisableProgramGroupPage=yes
DisableDirPage=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
OutputDir=..\dist
OutputBaseFilename=kumikiTV-{#Archivo}-Windows
SetupIconFile=..\arte\kumikitv.ico
UninstallDisplayIcon={app}\kumikiTV.exe
WizardStyle=modern
Compression=lzma2/max
SolidCompression=yes

[Languages]
Name: "es"; MessagesFile: "compiler:Languages\Spanish.isl"

[Tasks]
Name: "escritorio"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[InstallDelete]
; Al actualizar no deben quedar bibliotecas de la versión anterior.
Type: filesandordirs; Name: "{app}\_internal"

[Files]
Source: "..\dist\kumikiTV\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\kumikiTV"; Filename: "{app}\kumikiTV.exe"
Name: "{autodesktop}\kumikiTV"; Filename: "{app}\kumikiTV.exe"; Tasks: escritorio

[Run]
Filename: "{app}\kumikiTV.exe"; Description: "{cm:LaunchProgram,kumikiTV}"; Flags: nowait postinstall skipifsilent
; Al actualizar desde la app, se vuelve a abrir sola.
Filename: "{app}\kumikiTV.exe"; Flags: nowait; Check: Reabrir

[Code]
function Reabrir: Boolean;
begin
  Result := ExpandConstant('{param:reabrir|0}') = '1';
end;
