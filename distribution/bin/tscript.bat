@echo off
rem Runs the Tscript runtime of this installation, e.g.: tscript run my-project
rem
rem The installation is the directory above this script. Java: the one bundled with the
rem installation (runtime\java), else the one that installed it (runtime\java-home.txt, written
rem by 'tscript self install'), else JAVA_HOME, else java of the PATH. TSCRIPT_OPTS: further
rem JVM options. The Tscript home (library roots) is the installation, unless TSCRIPT_HOME is set.
setlocal
for %%I in ("%~dp0..") do set "INSTALLATION=%%~fI"
set "HOME_DIRECTORY=%INSTALLATION%"
if defined TSCRIPT_HOME set "HOME_DIRECTORY=%TSCRIPT_HOME%"
set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java.exe"
set "INSTALLED_JAVA_HOME="
if exist "%INSTALLATION%\runtime\java-home.txt" set /p INSTALLED_JAVA_HOME=<"%INSTALLATION%\runtime\java-home.txt"
if defined INSTALLED_JAVA_HOME if exist "%INSTALLED_JAVA_HOME%\bin\java.exe" set "JAVA=%INSTALLED_JAVA_HOME%\bin\java.exe"
if exist "%INSTALLATION%\runtime\java\bin\java.exe" set "JAVA=%INSTALLATION%\runtime\java\bin\java.exe"
"%JAVA%" -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 %TSCRIPT_OPTS% "-Dtscript.home=%HOME_DIRECTORY%" -jar "%INSTALLATION%\runtime\tscript.jar" %*
exit /b %ERRORLEVEL%
