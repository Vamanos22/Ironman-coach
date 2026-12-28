@echo off
setlocal
cd /d "%~dp0"

call :find
if defined JDK goto start

echo Java 11 is needed and was not found on this pc.
echo Your other Java version stays as it is.
echo.
echo Press a key to install Java 11 (Temurin), or close this window.
pause >nul
winget install --id EclipseAdoptium.Temurin.11.JDK -e --source winget
call :find
if defined JDK goto start

echo.
echo Java 11 was not found. Install it yourself from https://adoptium.net
echo Choose version 11, JDK, Windows x64. Then run this file again.
pause
exit /b 1

:start
set "JAVA_HOME=%JDK%"
echo Java: %JAVA_HOME%
call gradlew.bat run
if errorlevel 1 pause
exit /b

:find
set "JDK="
for %%V in (21 17 11) do for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-%%V*" "%ProgramFiles%\Java\jdk-%%V*" "%ProgramFiles%\Microsoft\jdk-%%V*") do if exist "%%~D\bin\javac.exe" set "JDK=%%~D"
exit /b
