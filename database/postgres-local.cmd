@echo off
REM PostgreSQL propio del proyecto (carpeta .pgdata, puerto 5434), con los binarios de PostgreSQL ya instalados.
REM No toca el servicio de Windows que use el puerto 5432.
REM   database\postgres-local.cmd init     crea el cluster, el usuario y la base "streamflix" (una sola vez)
REM   database\postgres-local.cmd start    lo arranca          database\postgres-local.cmd stop    lo detiene
REM   database\postgres-local.cmd status   indica si esta en marcha
REM Variables opcionales: PG_BIN (carpeta bin de PostgreSQL), STREAMFLIX_DB_PASSWORD (por defecto, la de desarrollo).
setlocal
if "%PG_BIN%"=="" for /d %%V in ("C:\Program Files\PostgreSQL\*") do if exist "%%V\bin\pg_ctl.exe" set "PG_BIN=%%V\bin"
if not exist "%PG_BIN%\pg_ctl.exe" ( echo No se encontro PostgreSQL. Define PG_BIN con su carpeta bin. & exit /b 1 )
set "DATA=%~dp0..\.pgdata"
set "PORT=5434"
if "%STREAMFLIX_DB_PASSWORD%"=="" set "STREAMFLIX_DB_PASSWORD=streamflix_demo"

if /i "%1"=="init" goto :init
if /i "%1"=="start" goto :start
if /i "%1"=="stop" ( "%PG_BIN%\pg_ctl.exe" -D "%DATA%" stop -m fast & exit /b )
if /i "%1"=="status" ( "%PG_BIN%\pg_ctl.exe" -D "%DATA%" status & exit /b )
echo Uso: postgres-local.cmd init^|start^|stop^|status
exit /b 1

:init
if exist "%DATA%\PG_VERSION" ( echo El cluster ya existe en %DATA% & exit /b 0 )
set "PWFILE=%TEMP%\sf-pw-%RANDOM%.txt"
> "%PWFILE%" echo %STREAMFLIX_DB_PASSWORD%
"%PG_BIN%\initdb.exe" -D "%DATA%" -U streamflix -E UTF8 --locale=C --auth-host=scram-sha-256 --auth-local=scram-sha-256 --pwfile="%PWFILE%" >nul
set "RC=%ERRORLEVEL%"
del "%PWFILE%"
if not "%RC%"=="0" ( echo Fallo initdb & exit /b 1 )
call :start || exit /b 1
set "PGPASSWORD=%STREAMFLIX_DB_PASSWORD%"
"%PG_BIN%\createdb.exe" -h localhost -p %PORT% -U streamflix streamflix || exit /b 1
echo Listo: base "streamflix" en localhost:%PORT%. El backend crea las tablas y siembra los datos al arrancar.
exit /b 0

:start
"%PG_BIN%\pg_ctl.exe" -D "%DATA%" status >nul 2>&1 && ( echo PostgreSQL del proyecto ya esta en marcha en el puerto %PORT% & exit /b 0 )
"%PG_BIN%\pg_ctl.exe" -D "%DATA%" -o "-p %PORT% -c listen_addresses=localhost" -l "%DATA%\postgres.log" -w start >nul 2>&1 || exit /b 1
echo PostgreSQL del proyecto en marcha en localhost:%PORT%
exit /b 0
