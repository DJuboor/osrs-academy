@echo off
rem OSRS Academy (README.txt): double-click to play. friends-zips writes this file with Windows line endings.
cd /d "%~dp0"
rem opened from inside the zip's preview, Windows unpacks this one file alone: say so instead of failing
if not exist "runtime\bin\javaw.exe" (
  echo The game has to be unzipped first.
  echo Right-click the downloaded zip, choose "Extract All", then open "OSRS Academy" in the new folder.
  pause
  exit /b 1
)
rem an update the last game downloaded but was closed before it started is left where it is: the game checks its
rem signature and build again and starts it itself (AcademyUpdate), since anything running as this user can write this folder
start "" "runtime\bin\javaw.exe" -jar client.jar --config config.json
