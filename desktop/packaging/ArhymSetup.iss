; Custom Windows Setup Installer for Arhym — Your Sound, Your Rhythm
[Setup]
AppId={{A7F4E912-3B6C-4D89-9A51-2026A7F4E912}
AppName=Arhym
AppVersion=2.1
AppVerName=Arhym 2.1
AppPublisher=Arhym
AppComments=Your Sound, Your Rhythm
DefaultDirName={localappdata}\Programs\Arhym
DefaultGroupName=Arhym
AllowNoIcons=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
SetupIconFile=G:\arhym\Opentune\desktop\packaging\icons\AppIcon.ico
UninstallDisplayIcon={app}\Arhym.exe
UninstallDisplayName=Arhym 2.1
WizardStyle=modern dynamic
DisableWelcomePage=no
OutputDir=G:\arhym\Opentune\desktop\packaging\build
OutputBaseFilename=Arhym-2.1-Payload
Compression=lzma2/fast
SolidCompression=yes

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &Desktop shortcut"; GroupDescription: "Additional shortcuts:"
Name: "startmenu"; Description: "Create a &Start Menu shortcut"; GroupDescription: "Additional shortcuts:"

[Files]
Source: "G:\arhym\Opentune\desktop\build\compose\binaries\main\app\Arhym\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\Arhym"; Filename: "{app}\Arhym.exe"; Tasks: startmenu
Name: "{group}\Uninstall Arhym"; Filename: "{uninstallexe}"; Tasks: startmenu
Name: "{autodesktop}\Arhym"; Filename: "{app}\Arhym.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Classes\arhym"; Flags: uninsdeletekey

[Run]
Filename: "{app}\Arhym.exe"; Description: "Launch Arhym"; Flags: nowait postinstall skipifsilent

[Code]
function AnimateWindow(hWnd: HWND; dwTime: DWORD; dwFlags: DWORD): BOOL;
  external 'AnimateWindow@user32.dll stdcall';

const
  AW_BLEND = $00080000;

procedure InitializeWizard();
begin
  WizardForm.WelcomeLabel1.Caption := 'Welcome to Arhym 2.1';
  WizardForm.WelcomeLabel2.Caption :=
    'Your Sound, Your Rhythm.' + #13#10 + #13#10 +
    'This wizard will install Arhym 2.1 on your computer with native Windows media controls, automatic multi-device sync, offline folder playback, and customizable layouts.';
  WizardForm.FinishedHeadingLabel.Caption := 'Arhym 2.1 is ready';
  WizardForm.FinishedLabel.Caption :=
    'Setup has finished installing Arhym 2.1. Click Finish to launch your sound.';
  AnimateWindow(WizardForm.Handle, 240, AW_BLEND);
end;

procedure CloseRunningArhym();
var
  ResultCode: Integer;
begin
  Exec('taskkill.exe', '/F /IM Arhym.exe', '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  CloseRunningArhym();
  Result := '';
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  DataDir: String;
  Answer: Integer;
begin
  if CurUninstallStep = usUninstall then
  begin
    CloseRunningArhym();
  end
  else if CurUninstallStep = usPostUninstall then
  begin
    DataDir := ExpandConstant('{%USERPROFILE}\.Arhym');
    if DirExists(DataDir) then
    begin
      if UninstallSilent then
        Answer := IDYES
      else
        Answer := MsgBox(
          'Do you also want to delete all Arhym user data (saved accounts, playlists, local library folders, settings, and cache) in:' + #13#10 + DataDir + '?',
          mbConfirmation, MB_YESNO or MB_DEFBUTTON2
        );
      if Answer = IDYES then
        DelTree(DataDir, True, True, True);
    end;
  end;
end;
