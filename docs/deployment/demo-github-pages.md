# Demo gratuita en GitHub Pages (solo frontend, datos simulados)

La forma más sencilla de enseñar FlowForge en el portfolio sin pagar nada: el dashboard se
publica en GitHub Pages en **modo demo**. No hay backend. Una simulación dentro del navegador
responde a las mismas rutas `/api/...` con los mismos JSON que la API real.

- URL resultante: `https://alexis-miranda.github.io/flowforge-etl/`
- Coste: 0 €. Sin tarjeta ni cuentas nuevas, porque el repositorio es público.
- Login: `demo` / `demo` (sirve cualquier usuario y contraseña). Cada visitante es ADMIN de
  su propia copia, así que puede ver todas las pantallas.
- Los datos viven en memoria y se reinician al recargar. Nadie ve lo que hace otro visitante.

## Qué se puede hacer en la demo

- Overview, ejecuciones, historial con filtros, pipelines, recibos FRONT, fuentes, usuarios y
  ajustes, con 6 ejecuciones de ejemplo: correctas, parciales y fallidas.
- **Subir un CSV de verdad.** El navegador lo lee y lo valida con las mismas reglas y los
  mismos mensajes que `CashValidator`. La ejecución pasa de QUEUED a RUNNING y después a su
  estado final paso a paso, como con el worker real.
- Subir otra vez el mismo contenido con otro nombre devuelve **409**, igual que la
  detección de duplicados por hash del backend. Prueba con
  `deploy/demo-data/cash-bnym-2026-12-01.csv`.
- Un aviso discreto, abajo a la derecha, indica "Demo con datos simulados" y enlaza al
  código.

## Publicarla (una sola vez)

1. En GitHub: **Settings > Pages > Build and deployment > Source: GitHub Actions**.
2. **Actions > Demo on GitHub Pages > Run workflow** (rama `main`).
3. Al terminar, el job `deploy` muestra la URL. Tarda unos 2 minutos.
4. Opcional: para que se vuelva a publicar sola con cada cambio del frontend en `main`, crea
   la variable de repositorio `DEMO_PAGES_ENABLED` = `true` en **Settings > Secrets and
   variables > Actions > Variables**.

## Probarla en local

```bash
cd frontend
VITE_DEMO_MODE=true npm run dev            # http://localhost:5173
# o, igual que en Pages:
VITE_DEMO_MODE=true npm run build -- --base=/flowforge-etl/ && npx vite preview --base=/flowforge-etl/
```

## Cómo está hecho (por si te lo preguntan en una entrevista)

- `src/demo/demoMode.ts`: `DEMO_MODE` lee `import.meta.env.VITE_DEMO_MODE`. Vite sustituye
  ese valor al compilar, así que en el build normal la condición es literalmente `false` y
  el bundler elimina el código de la demo. Comprobado: el bundle normal no contiene nada de
  la demo.
- `src/api/client.ts`: el único punto que hace `fetch`. En modo demo carga
  `src/demo/demoServer.ts` con un `import()` dinámico y le pasa la petición. Los componentes
  no saben que no hay backend.
- `src/demo/demoServer.ts`: la API simulada. Tiene un estado en memoria, datos de ejemplo,
  validación con `cashRules.ts`, SHA-256 con `crypto.subtle` y temporizadores para el
  procesamiento asíncrono.
- GitHub Pages no tiene reescrituras de URL. El workflow copia `index.html` a `404.html`,
  así una URL profunda como `/flowforge-etl/executions/…` carga la app igualmente, aunque
  con estado HTTP 404.

## Limitaciones

- No demuestra el backend en marcha (Spring Boot, PostgreSQL, RabbitMQ, outbox). Para eso
  está la versión completa con Docker Compose de [despliegue-demo.md](despliegue-demo.md).
  Enlaza el código y los tests desde el portfolio para que se vea el trabajo de backend.
- La validación del navegador replica las reglas del worker, pero no es el código Java. Si
  cambian las reglas en `CashValidator`, hay que actualizar `src/demo/cashRules.ts`.
