@echo off
rem Builds SnakeDuel.jar and the Windows installer (.exe) into the "installer" folder.
cd /d "%~dp0"
set PATH=C:\Program Files\Java\jdk-26.0.2.1\bin;C:\Program Files (x86)\WiX Toolset v3.14\bin;%PATH%

echo [1/4] Cleaning...
if exist out rmdir /s /q out
if exist build rmdir /s /q build
if exist installer rmdir /s /q installer
mkdir out
mkdir build
mkdir installer

echo [2/4] Compiling...
dir /s /b src\*.java > sources.txt
javac -d out @sources.txt
if errorlevel 1 goto err
del sources.txt
copy /y logo.png out\ >nul

echo [3/4] Creating JAR...
jar --create --file build\SnakeDuel.jar --main-class Main -C out .
if errorlevel 1 goto err

echo [4/4] Creating Windows installer (takes 1-2 minutes)...
jpackage --type exe --input build --dest installer --name SnakeDuel --main-jar SnakeDuel.jar --main-class Main --icon logo.ico --app-version 1.0 --vendor "SnakeDuel" --description "LAN Multiplayer Snake" --win-shortcut --win-menu --win-dir-chooser
if errorlevel 1 goto err

echo.
echo DONE!  Installer is in the "installer" folder.
goto end
:err
echo.
echo BUILD FAILED - see the messages above.
:end
pause
