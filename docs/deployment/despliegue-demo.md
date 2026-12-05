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

## 2. Dónde alojarlo: opción 100 % gratuita

**Recomendado: una VM "Always Free" de Oracle Cloud (Ampere A1, ARM) con Docker Compose y un
subdominio gratuito de DuckDNS.** Coste: 0 €, siempre que no salgas de los recursos Always
Free (sección 2.2).

Por qué esta opción y no otras gratuitas (comprobado en diciembre de 2026):

| Opción | Por qué no encaja |
| --- | --- |
| **Oracle Always Free, Ampere A1** | **Encaja.** Hasta 2 OCPU y 12 GB de RAM en total, 200 GB de disco y 10 TB de tráfico de salida al mes, sin caducidad. Los 4 servicios comparten volumen y red privada, igual que en local. |
| Oracle Always Free, AMD micro | 1 GB de RAM: no caben dos JVM más Postgres y RabbitMQ, y mucho menos el build. |
| Google Cloud, e2-micro | 1 GB de RAM, solo en regiones de EE. UU. y 1 GB de tráfico de salida al mes. |
| Render (free) | Los *background workers* no tienen plan gratuito, el Postgres gratuito caduca a los 30 días y no hay disco persistente. |
| Railway / Fly.io | No tienen un plan gratuito permanente que cubra 2 JVM, Postgres y RabbitMQ. Además, sus volúmenes son de un solo servicio, y la API y el worker tienen que compartir ficheros. |

**No hacen falta cambios para ARM.** Todas las imágenes base (`maven`, `eclipse-temurin`,
`node`, `caddy`, `postgres`, `rabbitmq`, `curlimages/curl`) publican variante `arm64`, y
como las imágenes se compilan en la propia VM, Docker elige esa variante automáticamente.

### 2.1 Limitaciones que debes conocer

- **Tarjeta para verificar la cuenta.** Oracle pide una tarjeta de crédito o débito al
  registrarte, para verificar tu identidad. Hace una retención temporal pequeña y no cobra
  mientras la cuenta siga siendo "Free Tier". Las tarjetas prepago y las virtuales suelen
  rechazarse.
- **Región de origen.** Eliges una "home region" al registrarte y no se puede cambiar. Las VM
  Always Free solo se crean ahí. Elige una cercana: Madrid (`eu-madrid-1`) o
  Frankfurt/Ámsterdam.
- **"Out of host capacity".** Si en tu región no quedan máquinas A1 libres, la consola da ese
  error. Prueba otro *availability domain* o vuelve a intentarlo a otra hora. Es lo más
  frustrante de esta opción.
- **Límites recortados en 2026.** Oracle redujo el cupo A1 de 4 OCPU / 24 GB a 2 OCPU / 12 GB
  el 15 de junio de 2026, sin anunciarlo. Puede volver a cambiar: revisa *Governance &
  Administration > Limits, Quotas and Usage* en la consola.
- **Reclamación por inactividad.** Oracle puede parar una VM Always Free si, durante 7 días,
  el percentil 95 de CPU, la red y la memoria están **todos** por debajo del 20 %. Una demo
  con pocas visitas cumpliría lo de CPU y red, así que la defensa es la memoria
  (sección 2.2).
- **No pases a "Pay As You Go"** si no quieres arriesgarte a pagar. Esa modalidad evita la
  reclamación y los errores de capacidad, pero deja de ser imposible que te cobren si creas
  algo fuera de los límites gratuitos.

### 2.2 Tamaño de la VM

Crea la VM con **1 OCPU y 4 GB de RAM**. Es la mitad del cupo gratuito, así que te queda
margen.

Medido en local tras procesar los datos de ejemplo, el stack usa unos 480 MB de RAM (API
~185 MB, worker ~120 MB, RabbitMQ ~90 MB, Postgres ~75 MB, Caddy ~17 MB). En 4 GB eso es un
12 %, por debajo del umbral de inactividad. Para quedar por encima, `deploy/.env` permite
reservar la memoria de las JVM al arrancar:

```bash
FLOWFORGE_API_JAVA_OPTS=-Xms400m -Xmx480m -XX:+AlwaysPreTouch -XX:+ExitOnOutOfMemoryError
FLOWFORGE_WORKER_JAVA_OPTS=-Xms400m -Xmx480m -XX:+AlwaysPreTouch -XX:+ExitOnOutOfMemoryError
```

Con eso el uso sube a unos 1,1–1,2 GB (~28 %). No es un truco para gastar CPU. Es memoria
que la JVM ocupa de todas formas en cuanto la aplicación tiene carga.

## 3. Requisitos previos

1. Cuenta de Oracle Cloud Free Tier (no la crees hasta que lo decidas), con tu tarjeta para la
   verificación.
2. Un subdominio gratuito en [DuckDNS](https://www.duckdns.org) (entras con GitHub o
   Google), por ejemplo `flowforge-alex.duckdns.org`. Sin dominio la demo funciona por
   `http://IP`, pero sin HTTPS, y con HTTP Basic eso significa que la contraseña de la demo
   viaja en claro.
3. Una clave SSH en tu ordenador (`ssh-keygen -t ed25519`).

## 4. Paso a paso

### 4.1 Crear la VM en Oracle Cloud

En *Compute > Instances > Create instance*:

- **Image:** Canonical Ubuntu 24.04 (la variante `aarch64`, marcada como *Always Free
  Eligible*).
- **Shape:** *Ampere* → `VM.Standard.A1.Flex`, **1 OCPU, 4 GB**.
- **Networking:** crea una VCN nueva con subred pública y marca *Assign a public IPv4
  address*.
- **SSH keys:** pega tu clave pública (`~/.ssh/id_ed25519.pub`).
- **Boot volume:** el tamaño por defecto (unos 50 GB) entra en los 200 GB gratuitos.

Abre los puertos web: *Networking > Virtual Cloud Networks > tu VCN > Security Lists >
Default Security List > Add Ingress Rules*, con origen `0.0.0.0/0`, protocolo TCP y puertos
de destino **80** y **443**. El 22 ya viene abierto.

### 4.2 DNS en DuckDNS

En duckdns.org, crea el subdominio y escribe la IP pública de la VM en *current ip*. Espera a
que `dig +short flowforge-alex.duckdns.org` devuelva esa IP antes de arrancar Caddy, o el
certificado fallará.

### 4.3 Preparar el servidor

```bash
ssh ubuntu@IP_DEL_SERVIDOR      # en las imágenes de Oracle el usuario es "ubuntu"

# Actualizaciones de seguridad automáticas
sudo apt update && sudo apt -y upgrade
sudo apt -y install unattended-upgrades git iptables-persistent
sudo dpkg-reconfigure -f noninteractive unattended-upgrades

# Las imágenes Ubuntu de Oracle traen reglas de iptables que rechazan todo salvo SSH,
# aunque la Security List permita 80/443. Ábrelos también aquí y guarda las reglas:
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80 -j ACCEPT
sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
sudo netfilter-persistent save

# Docker Engine + plugin compose (script oficial; instala la versión arm64)
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu
exit    # vuelve a entrar para que el grupo docker tenga efecto
```

En `/etc/ssh/sshd_config` comprueba que están `PermitRootLogin no` y
`PasswordAuthentication no` (en Oracle ya vienen así).

### 4.4 Clonar y configurar

```bash
ssh ubuntu@IP_DEL_SERVIDOR
git clone https://github.com/Alexis-miranda/flowforge-etl.git
cd flowforge-etl/deploy
cp .env.example .env
chmod 600 .env
nano .env
```

Rellena `.env`:

| Variable | Valor |
| --- | --- |
| `SITE_ADDRESS` | tu subdominio (`flowforge-alex.duckdns.org`) o `:80` si no tienes |
| `POSTGRES_PASSWORD` | `openssl rand -base64 24` |
| `RABBITMQ_PASSWORD` | solo letras y números: `openssl rand -hex 16` |
| `FLOWFORGE_ADMIN_USERNAME` / `_PASSWORD` | tu cuenta ADMIN privada, ≥ 12 caracteres |
| `FLOWFORGE_DEMO_USERNAME` / `_PASSWORD` | la cuenta que publicarás en el portfolio, ≥ 12 caracteres |
| `FLOWFORGE_MAX_UPLOAD_BYTES` / `MAX_UPLOAD_SIZE` | `1048576` / `1MB` |
| `FLOWFORGE_SEED_DEMO_DATA` | `true` |
| `FLOWFORGE_API_JAVA_OPTS` / `FLOWFORGE_WORKER_JAVA_OPTS` | las líneas de la sección 2.2 (descoméntalas) |

`deploy/.env` está en `.gitignore`. No lo subas nunca al repositorio.

### 4.5 Arrancar

```bash
docker compose up -d --build
docker compose ps          # api "healthy", el resto "Up"; seed termina con "Exited (0)"
docker compose logs seed   # "seed: queued cash-bnym-2026-12-0X.csv" x3
```

La primera compilación tarda bastantes minutos en 1 OCPU (Maven y npm descargan dependencias). Las siguientes reutilizan la caché.

### 4.6 Comprobar

```bash
curl -I https://flowforge-alex.duckdns.org                 # 200
curl -s -o /dev/null -w '%{http_code}\n' \
  https://flowforge-alex.duckdns.org/actuator/health       # 404: no expuesto
curl -s -u "demo:LA_CLAVE_DEMO" \
  https://flowforge-alex.duckdns.org/api/executions?size=3 # tres ejecuciones de ejemplo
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

> Demo: https://flowforge-alex.duckdns.org · usuario `demo` · contraseña `…` (solo lectura).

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
- La demo depende de que Oracle mantenga su Always Free y no reclame la VM (sección 2.1). Haz un backup de la base de datos de vez en cuando (sección 6) para poder recrearla en otro sitio.
- El build de las imágenes se ejecuta en el propio servidor. Para algo más serio, publica
  las imágenes desde CI en un registro (GHCR) y haz `docker compose pull`.
