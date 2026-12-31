@echo off
setlocal
set "PYTHONUTF8=1"
cd /d "%~dp0"
if not exist "requirements.txt" (echo Extract the entire project ZIP before running this script. & pause & exit /b 1)
echo Build and publish Elite Vision Windows 503 to blbaeten-lab/FreeViewTV.
echo Only a fresh candidate passing all build gates will be published.
where gh >nul 2>&1 || goto :fail
where py >nul 2>&1 || goto :fail
choice /C YN /N /M "Approve build and public release? [Y/N]: "
if errorlevel 2 exit /b 0
if not errorlevel 1 exit /b 1
gh auth status || goto :fail
py -3.12 -m venv .build-venv || goto :fail
set "PY=.build-venv\Scripts\python.exe"
"%PY%" -m pip install -r requirements.txt || goto :fail
"%PY%" -m pip check || goto :fail
"%PY%" build_and_publish.py --publish || goto :fail
echo Build and publishing completed. Update from the currently installed application.
pause
exit /b 0
:fail
echo Build or publishing stopped. Review the output and build-checks logs.
echo If the build passed but publishing failed, use Publish-Windows.cmd to retry that exact release.
pause
exit /b 1
