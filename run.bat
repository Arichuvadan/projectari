@echo off
setlocal
if not exist out mkdir out
javac -d out src\com\projectari\voting\*.java
if errorlevel 1 exit /b 1
java -cp out com.projectari.voting.ElectionServer
