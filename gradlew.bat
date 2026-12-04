@echo off
setlocal
set GRADLE_VERSION=8.14.4
set GRADLE_HOME_DIR=%USERPROFILE%\.gradle\wrapper\dists\gradle-%GRADLE_VERSION%-bin\local
set GRADLE_BIN=%GRADLE_HOME_DIR%\gradle-%GRADLE_VERSION%\bin\gradle.bat
if not exist "%GRADLE_BIN%" (
  if not exist "%GRADLE_HOME_DIR%" mkdir "%GRADLE_HOME_DIR%"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$u='https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip';$z='%GRADLE_HOME_DIR%\gradle.zip';Invoke-WebRequest $u -OutFile $z;Expand-Archive -Force $z '%GRADLE_HOME_DIR%'"
)
call "%GRADLE_BIN%" %*
