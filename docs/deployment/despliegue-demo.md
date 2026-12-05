# Despliegue de la demo pública

Esta guía explica cómo publicar FlowForge ETL como demo de portfolio con Docker Compose en
un único servidor. Todo lo que aparece aquí está en `Dockerfile`, `frontend/Dockerfile`,
`frontend/Caddyfile` y `deploy/`.

> Estado: es una demo de un MVP, no un despliegue de producción. Mira la sección
> "Limitaciones" antes de compartir el enlace.

## 1. Qué se despliega

```
Internet ──► web (Caddy: dashboard + HTTPS + proxy /api) ──► api (Spring Boot)
                                                              │
                                     postgres 17 ◄────────────┤
                                                              │  outbox
                                     rabbitmq 4  ◄── worker ◄─┘
                                                     (lee /data/uploads, escribe /data/output)
```

| Servicio | Imagen | Publica puertos |
| --- | --- | --- |
| `web` | `frontend/Dockerfile` (build de Vite servido por Caddy) | 80 y 443 |
| `api` | `Dockerfile`, target `api` | no |
| `worker` | `Dockerfile`, target `worker` | no |
| `postgres` | `postgres:17-alpine` | no |
| `rabbitmq` | `rabbitmq:4.1-alpine` | no |
| `seed` | `curlimages/curl`, se ejecuta una vez | no |

Decisiones importantes:

- **Un único origen.** Caddy sirve el dashboard y reenvía `/api/*` a la API. El navegador
  nunca habla con otro dominio, así que no hace falta CORS y el puerto 8080 no se expone.
- **Volumen compartido `/data`.** La API guarda el CSV subido y el worker lo lee por ruta.
  Por eso los dos contenedores montan el mismo volumen, y por eso necesitamos un único host
  (ver sección 2).
- **HTTPS automático.** Si `SITE_ADDRESS` es un dominio, Caddy pide y renueva el certificado
  de Let's Encrypt sin configuración extra.
- **Cabecera `WWW-Authenticate` eliminada en el proxy.** La API usa HTTP Basic. En una
  petición del mismo origen esa cabecera haría que el navegador abriera su ventana de login
  nativa encima del formulario del dashboard.
- **`/actuator/health` no es público.** Solo lo usan los healthchecks de Docker; Caddy
  responde 404 desde fuera.

## 2. Dónde alojarlo (recomendación)

**Recomendado: una VM pequeña con Docker Compose, por ejemplo Hetzner Cloud CX23**
(2 vCPU, 4 GB RAM, 40 GB NVMe, IPv4 incluida; 5,99 €/mes sin IVA según su web en diciembre
de 2026, unos 7,25 €/mes con el 21 % de IVA).

Por qué una VM y no un PaaS:

| Opción | Problema para este proyecto |
| --- | --- |
| Render (free) | Los *background workers* no tienen plan gratuito, el Postgres gratuito caduca a los 30 días y los servicios gratuitos no tienen disco persistente. |
| Railway (Hobby, 5 $/mes + uso) | Cobra la RAM a 10 $/GB/mes: dos JVM + Postgres + RabbitMQ superan con facilidad los 5 $ incluidos. Además, un volumen pertenece a un servicio, y la API y el worker necesitan compartir ficheros. |
| Fly.io | Mismo problema de volúmenes por máquina, y hay que gestionar 5 apps. |
| **VM + Compose** | Coste fijo y bajo, los 4 servicios comparten volumen y red privada, y es exactamente lo que se ejecuta en local. |

Alternativa gratuita: Oracle Cloud "Always Free" (VM ARM). Las imágenes usadas existen para
ARM, pero la disponibilidad de esas VMs varía mucho por región y el alta pide tarjeta.

Medido en local tras procesar los datos de ejemplo, el stack usa unos 480 MB de RAM
(API ~185 MB, worker ~120 MB, RabbitMQ ~90 MB, Postgres ~75 MB, Caddy ~17 MB). Los límites
del compose suman unos 2,2 GB como techo, así que una VM de 2 GB funciona y una de 4 GB deja
margen para el build, que es lo que más memoria consume.

## 3. Requisitos previos

1. Una cuenta en el proveedor (no la crees hasta decidirlo).
2. Opcional pero recomendado: un dominio o subdominio, por ejemplo `flowforge.tudominio.dev`.
   Sin dominio la demo funciona por `http://IP`, pero sin HTTPS, y con HTTP Basic eso
   significa que la contraseña de la demo viaja en claro.
3. Una clave SSH en tu ordenador (`ssh-keygen -t ed25519`).

## 4. Paso a paso

### 4.1 Crear el servidor

- Imagen: Ubuntu 24.04 LTS.
- Tipo: CX23 (o equivalente con 4 GB).
- Añade tu clave SSH pública.
- Firewall del proveedor: permite entrada en **22, 80 y 443** (TCP) y, para HTTP/3, 443 UDP.
  Nada más.

### 4.2 DNS (si usas dominio)

Crea un registro `A` de `flowforge.tudominio.dev` apuntando a la IPv4 del servidor. Espera a
que `dig +short flowforge.tudominio.dev` devuelva esa IP antes de arrancar Caddy, o el
certificado fallará.

### 4.3 Preparar el servidor

```bash
ssh root@IP_DEL_SERVIDOR

# Usuario sin privilegios para la app
adduser --disabled-password --gecos "" flowforge
usermod -aG sudo flowforge
rsync --archive --chown=flowforge:flowforge ~/.ssh /home/flowforge

# Actualizaciones de seguridad automáticas
apt update && apt -y upgrade
apt -y install unattended-upgrades git
dpkg-reconfigure -f noninteractive unattended-upgrades

# Docker Engine + plugin compose (repositorio oficial)
curl -fsSL https://get.docker.com | sh
usermod -aG docker flowforge
```

Después, en `/etc/ssh/sshd_config`, pon `PermitRootLogin no` y `PasswordAuthentication no`, y
ejecuta `systemctl restart ssh`. Comprueba antes que puedes entrar como `flowforge`.

### 4.4 Clonar y configurar

```bash
ssh flowforge@IP_DEL_SERVIDOR
git clone https://github.com/Alexis-miranda/flowforge-etl.git
cd flowforge-etl/deploy
cp .env.example .env
chmod 600 .env
nano .env
```

Rellena `.env`:

| Variable | Valor |
| --- | --- |
| `SITE_ADDRESS` | tu dominio (`flowforge.tudominio.dev`) o `:80` si no tienes |
| `POSTGRES_PASSWORD` | `openssl rand -base64 24` |
| `RABBITMQ_PASSWORD` | solo letras y números: `openssl rand -hex 16` |
| `FLOWFORGE_ADMIN_USERNAME` / `_PASSWORD` | tu cuenta ADMIN privada, ≥ 12 caracteres |
| `FLOWFORGE_DEMO_USERNAME` / `_PASSWORD` | la cuenta que publicarás en el portfolio, ≥ 12 caracteres |
| `FLOWFORGE_MAX_UPLOAD_BYTES` / `MAX_UPLOAD_SIZE` | `1048576` / `1MB` |
| `FLOWFORGE_SEED_DEMO_DATA` | `true` |

`deploy/.env` está en `.gitignore`. No lo subas nunca al repositorio.

### 4.5 Arrancar

```bash
docker compose up -d --build
docker compose ps          # api "healthy", el resto "Up"; seed termina con "Exited (0)"
docker compose logs seed   # "seed: queued cash-bnym-2026-12-0X.csv" x3
```

La primera compilación tarda varios minutos (Maven y npm descargan dependencias).

### 4.6 Comprobar

```bash
curl -I https://flowforge.tudominio.dev                 # 200
curl -s -o /dev/null -w '%{http_code}\n' \
  https://flowforge.tudominio.dev/actuator/health       # 404: no expuesto
curl -s -u "demo:LA_CLAVE_DEMO" \
  https://flowforge.tudominio.dev/api/executions?size=3 # tres ejecuciones de ejemplo
```

Abre la URL en el navegador e inicia sesión con la cuenta demo. Deberías ver 3 ejecuciones:
una correcta y dos con éxito parcial y registros rechazados con su motivo.

## 5. Cómo está pensada la demo pública

- **Cuenta demo de solo lectura.** `FLOWFORGE_DEMO_USERNAME` crea (o actualiza) un VIEWER al
  arrancar. Puede ver ejecuciones, pasos, registros aceptados y rechazados y recibos FRONT,
  pero no subir ficheros ni administrar usuarios: lo impide el backend, no el frontend.
- **No puede cambiar su contraseña** (`403`), para que un visitante no deje fuera a los
  demás. Su contraseña se restablece al valor de `.env` en cada arranque.
- **Datos precargados.** El servicio `seed` sube `deploy/demo-data/*.csv` a través de la API
  real la primera vez (solo si no hay ejecuciones). Para cambiar los ejemplos, edita esos
  CSV antes del primer arranque. Son datos sintéticos.
- **Límite de subida.** 1 MiB en la API y en Caddy. Solo afecta a tu cuenta ADMIN, porque la
  cuenta demo no puede subir.
- **Duplicados por contenido.** Subir el mismo contenido con otro nombre devuelve `409`; dos
  ficheros distintos con el mismo nombre se aceptan. El identificador interno del fichero
  es `nombre.<8 primeros hex del SHA-256>.csv`.
- **Rutas del worker restringidas.** El worker solo lee de `/data/uploads` y escribe en
  `/data/output`, aunque alguien consiga encolar un mensaje con otra ruta.

Texto sugerido para el portfolio:

> Demo: https://flowforge.tudominio.dev · usuario `demo` · contraseña `…` (solo lectura).

## 6. Operación

```bash
cd ~/flowforge-etl/deploy

# Actualizar a la última versión de main
git pull && docker compose up -d --build

# Logs
docker compose logs -f api worker

# Backup de la base de datos
docker compose exec -T postgres pg_dump -U flowforge flowforge | gzip > backup-$(date +%F).sql.gz

# Restaurar en una base vacía
gunzip -c backup-AAAA-MM-DD.sql.gz | docker compose exec -T postgres psql -U flowforge flowforge

# Reiniciar la demo desde cero (BORRA todos los datos, certificados incluidos)
docker compose down -v && docker compose up -d
```

Si borras volúmenes a menudo, conserva al menos `caddy-data`
(`docker volume rm flowforge_postgres-data flowforge_flowforge-files flowforge_rabbitmq-data`)
para no chocar con los límites de emisión de Let's Encrypt.

Si cambias `FLOWFORGE_ADMIN_PASSWORD` en `.env` después del primer arranque, no tiene efecto:
el ADMIN inicial solo se crea cuando no existe ninguno. Cambia la contraseña desde el
dashboard (Usuarios).

## 7. Limitaciones conocidas

- HTTP Basic con credenciales en memoria del navegador: aceptable para una demo con HTTPS,
  no como solución de identidad de producción.
- No hay rate limiting ni bloqueo por intentos fallidos. BCrypt (coste 12) frena la fuerza
  bruta, pero si la demo recibe abuso, añade fail2ban sobre los logs de Caddy o un proxy
  con límite de peticiones.
- No hay métricas, alertas ni backups automáticos; la sección 6 es manual.
- Una ejecución interrumpida por la caída del worker se marca como FAILED, no se reanuda.
- El build de las imágenes se ejecuta en el propio servidor. Para algo más serio, publica
  las imágenes desde CI en un registro (GHCR) y haz `docker compose pull`.
