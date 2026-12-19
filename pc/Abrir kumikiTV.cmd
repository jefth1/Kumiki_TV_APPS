@echo off
setlocal
set "KUMIKI_MSYS=%SystemDrive%\msys64\ucrt64\bin"
if exist "%KUMIKI_MSYS%\python.exe" (
  set "PATH=%KUMIKI_MSYS%;%PATH%"
  "%KUMIKI_MSYS%\python.exe" "%~dp0reproductor.py"
) else (
  python "%~dp0reproductor.py"
)
if errorlevel 1 pause
