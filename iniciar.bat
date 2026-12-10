@echo off
REM StreamFlix AI - arranque de la demo (backend + frontend)
REM Requisitos: JDK 21 (JAVA_HOME) y Node.js. PostgreSQL es opcional: "docker compose up -d".
setlocal
if "%JAVA_HOME%"=="" if exist "D:\JDK21\bin\java.exe" set "JAVA_HOME=D:\JDK21"
cd /d "%~dp0"
if not exist backend\target\backend-1.0.0.jar (
  echo Compilando backend y motor de recomendacion...
  call mvnw.cmd -B -q install -DskipTests || goto :error
)
REM PostgreSQL propio del proyecto (puerto 5434) si se creo con "database\postgres-local.cmd init"; si no, el backend usa H2
if exist .pgdata\PG_VERSION call database\postgres-local.cmd start
if not exist frontend\node_modules (
  echo Instalando dependencias del frontend...
  pushd frontend && call npm install --no-audit --no-fund && popd
)
start "StreamFlix backend" cmd /k "cd /d %~dp0backend && "%JAVA_HOME%\bin\java" -jar target\backend-1.0.0.jar"
start "StreamFlix frontend" cmd /k "cd /d %~dp0frontend && npx vite --port 5173"
REM Voz a texto local (opcional): sin Python el microfono avisa de que no esta activo y el resto funciona igual
where python >nul 2>nul && start "StreamFlix voz" cmd /k "cd /d %~dp0 && python voice-service\stt_server.py"
echo Abriendo http://localhost:5173 (el backend tarda unos segundos en arrancar)...
timeout /t 12 >nul
start http://localhost:5173
goto :eof
:error
echo Error al compilar. Revisa que JAVA_HOME apunte a un JDK 21.
pause
