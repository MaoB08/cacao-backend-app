# CacaoScan - Módulo de Autenticación (Backend)

Este repositorio contiene el backend del módulo síncrono de autenticación y registro de agricultores para la aplicación móvil **CacaoScan AI Vision**. Está construido sobre Spring Boot 3.x, Spring Security, JWT, PostgreSQL, Redis y Flyway.

---

## 🛠️ Tecnologías y Stack

* **Java 17** y **Spring Boot 3.3.x**
* **Spring Security + JWT** (Access Token de 15 min y Refresh Token persistido en BD)
* **PostgreSQL** para la persistencia relacional de usuarios y tokens.
* **Redis** para el control de intentos fallidos (Rate Limiting), blacklist de tokens y tokens temporales de recuperación.
* **Maildev** como servidor SMTP de prueba local para capturar correos de restablecimiento de contraseña.
* **Flyway** para migraciones de bases de datos versionadas.
* **Springdoc OpenAPI** para la documentación interactiva de endpoints.

---

## 📋 Requisitos Previos

Asegúrate de tener instalados los siguientes componentes:
* **Java 17 (JDK)**
* **Maven**
* **Docker y Docker Compose**

---

## 🚀 Guía de Configuración Local (Menos de 10 Minutos)

### 1. Iniciar Servicios Externos (Base de Datos, Redis, Maildev)
Desde `cacao-backend-app`, levanta la infraestructura con Docker Compose:

```bash
docker compose up -d
```

Esto levantará:
* **PostgreSQL:** en `localhost:5433` (credenciales locales: `cacaouser` / `cacaopassword`)
* **Redis:** en `localhost:6379`
* **Maildev:** servidor SMTP en `localhost:1025` y consola web de correos en `http://localhost:1080`

### 2. Configurar Variables de Entorno
Copia el archivo `.env.example` a `.env` en `cacao-backend-app` antes de ejecutar Docker Compose y ajusta las variables locales:

```bash
cp .env.example .env
```

Docker Compose lee `.env` automáticamente para sustituir variables de su archivo Compose. Spring Boot ejecutado desde Maven o el IDE **no** carga ese archivo por sí solo: configura al menos `JWT_SECRET` en el entorno del proceso y genera una clave nueva de al menos 32 bytes para cada entorno. En PowerShell:

```powershell
$env:JWT_SECRET = '<clave aleatoria de al menos 32 bytes>'
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:REDIS_PASSWORD = '<la misma que en .env>'
$env:ML_SERVICE_API_KEY = '<la misma que en .env>'
```

En `.env` define también `REDIS_PASSWORD` y `ML_SERVICE_API_KEY`: Docker Compose no arranca Redis ni el servicio ML sin ellas.

#### Perfiles

- **Sin perfil (producción):** solo migraciones de esquema (`db/migration`), Swagger desactivado, CORS sin orígenes y `DB_PASSWORD` obligatoria. Si la base contiene las cuentas demo, se desactivan al arrancar (`DemoAccountGuard`).
- **`dev` (o `local`):** añade los datos demo de `db/seed-dev` (V2, V9, V13, V15), reactiva y completa las cuentas demo, habilita Swagger y los orígenes CORS de la red local.

Las cuentas demo (`agricultor@cacao.com`, `experto@cacao.com`, `pedro.cacao@cacao.com`) tienen contraseña conocida: no uses el perfil `dev` en un servidor accesible por otras personas.

### 3. Compilar y Ejecutar la Aplicación
Ejecuta las migraciones y levanta el servidor web:

```bash
mvn spring-boot:run
```

El proyecto no incluye Maven Wrapper; usa Maven instalado.

El backend estará disponible en: `http://localhost:8080`

---

## 💾 Copias de seguridad

Los scripts de `scripts/` usan PowerShell y el contenedor `cacaoscan-postgres`. Las copias contienen datos personales: guárdalas en un disco privado, fuera del repositorio y, mejor, fuera de este equipo.

```powershell
# Copiar base y fotos (se puede hacer con la app en uso; conserva las últimas 14)
powershell -ExecutionPolicy Bypass -File scripts\respaldo.ps1 -Destino D:\Respaldos

# Restaurar en una base nueva y comprobarla. Nunca sobrescribe lo que ya existe
powershell -ExecutionPolicy Bypass -File scripts\restaurar.ps1 -Respaldo D:\Respaldos\cultivia_AAAAMMDD_HHMMSS -FotosDestino D:\uploads_restauradas

# Ver qué fotos no menciona ningún registro (solo informa; con -Mover las aparta, nunca borra)
powershell -ExecutionPolicy Bypass -File scripts\fotos_huerfanas.ps1
```

Para volver a trabajar con una copia restaurada, arranca el backend con `DB_NAME=cacaodb_restaurada` y `UPLOADS_DIR` apuntando a las fotos restauradas. Sin `-Destino`, las copias van a `CultivIA-respaldos` en tu carpeta de usuario. No hay una tarea programada: hay que ejecutar el respaldo o programarlo.

---

## 📈 Medir cuántas personas aguanta

```powershell
mvn package -DskipTests
powershell -ExecutionPolicy Bypass -File carga\medir.ps1 -Usuarios '200,400' -Borrar
```

Simula personas que abren Casa, el mapa, el historial y las ventas, con pausas de 1 a 3 segundos. Usa k6 en Docker, una base aparte (`cacaodb_carga`) con datos inventados y su propio backend en el puerto 8090: no toca `cacaodb` ni sirve para apuntar a un servidor remoto. Cierra otros programas antes; se corta sola si falta memoria.

Resultado del 17-12-2026 en un portátil de 12 hilos y 16 GB, con todo en el mismo equipo. El p95 es el tiempo que no supera el 95 % de las peticiones:

| Personas a la vez | p95 antes | p95 ahora | Errores |
|---|---|---|---|
| 200 | 40 ms | 28 ms | 0 % |
| 400 | 512 ms | 31 ms | 0 % |
| 600 | sin medir | 58 ms | 0 % |

No incluye el diagnóstico con IA, la subida de fotos ni la velocidad de la red del teléfono. Las conexiones a la base se ajustan con `DB_POOL_SIZE` (20 por defecto).

---

## 📖 Documentación de la API (OpenAPI)

Una vez que la aplicación esté corriendo, puedes acceder a la documentación interactiva y probar los endpoints desde Swagger UI en:
👉 **[http://localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html)** (solo con el perfil `dev` o `SWAGGER_ENABLED=true`)

### Resumen de Endpoints:

| Método | Endpoint | Descripción | Acceso |
| :--- | :--- | :--- | :--- |
| **POST** | `/api/v1/auth/register` | Registro de un nuevo agricultor | Público |
| **POST** | `/api/v1/auth/login` | Inicio de sesión, devuelve tokens y datos de usuario | Público |
| **POST** | `/api/v1/auth/refresh` | Renueva el Access Token usando un Refresh Token | Público |
| **POST** | `/api/v1/auth/forgot-password` | Envía correo local con token para restablecer clave | Público |
| **POST** | `/api/v1/auth/reset-password` | Cambia la contraseña con el token de recuperación | Público |

---

## 🛡️ Reglas de Negocio Implementadas

1. **Rate Limiting (Redis):** Máximo 5 intentos de inicio de sesión fallidos por email+IP en 15 minutos. Si se excede, la cuenta se bloquea temporalmente devolviendo un error `423 Locked` y un indicador `retryAfter` (tiempo en segundos para reintentar).
2. **Seguridad JWT:** Contraseñas hasheadas con BCrypt. Access Token de vida corta (15 min) y Refresh Token persistido de forma segura hasheado en PostgreSQL.
3. **Recuperación Segura:** El endpoint `/forgot-password` no revela si el email está registrado o no (seguridad contra enumeración). Genera un token UUID de uso único almacenado en Redis con TTL de 30 minutos.
4. **Invalidación de Sesión:** Tras cambiar con éxito la contraseña en `/reset-password`, se eliminan todos los refresh tokens activos del usuario, cerrando sesión en todos los dispositivos.
