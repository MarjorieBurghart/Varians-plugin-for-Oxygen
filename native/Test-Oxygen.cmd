@echo off
setlocal
where node.exe >nul 2>nul || (echo Node.js 20+ requis. & pause & exit /b 1)
set "APP=%~1"
if not defined APP for /d %%D in ("%ProgramFiles%\Oxygen XML Editor 29*") do if exist "%%D\oxygen.exe" set "APP=%%D\oxygen.exe"
if not defined APP set /p "APP=Chemin complet de oxygen.exe : "
if not defined APP exit /b 1
echo Fermer Oxygen et sauvegarder la disposition. Test local de 32 panneaux, sans souris ni reseau.
choice /M "Lancer le test"
if errorlevel 2 exit /b 1
node "%~dp0Oxygen.cjs" "%APP%"
set "RC=%ERRORLEVEL%"
pause
exit /b %RC%
