@echo off
rem Quick test: compiles and starts TWO game windows on this computer.
cd /d "%~dp0"
set PATH=C:\Program Files\Java\jdk-26.0.2.1\bin;%PATH%
if exist out rmdir /s /q out
mkdir out
dir /s /b src\*.java > sources.txt
javac -d out @sources.txt
if errorlevel 1 goto err
del sources.txt
copy /y logo.png out\ >nul
start "" java -cp out Main
timeout /t 1 /nobreak >nul
start "" java -cp out Main
echo.
echo Two windows started. In window 1 click Host Game, in window 2 click Join Game and enter 127.0.0.1
goto end
:err
echo.
echo COMPILE ERROR - see messages above.
:end
pause
