# Nerath — Fabric 1.21.1 + GeckoLib

Entidad hostil acuática (`nerath:nerath`). Mappings Yarn 1.21.1, Java 21.

## 1. Assets (solo 2 exportaciones, sin tocar el modelo)
La textura ya está extraída tal cual del `.bbmodel` (`textures/entity/nerath.png`, 512×512).
Abre `tools/nerath.bbmodel` en Blockbench (con el plugin GeckoLib) y exporta:

| Blockbench | Destino |
|---|---|
| File ▸ Export ▸ Export GeckoLib Model | `src/main/resources/assets/nerath/geo/nerath.geo.json` |
| Animation ▸ Export GeckoLib Animations | `src/main/resources/assets/nerath/animations/nerath.animation.json` |

Los nombres de animación deben ser exactamente `idle`, `swim_fast` y `grab_and_dive` (así están en el .bbmodel).
Si Blockbench los exporta con prefijo (`animation.nerath.idle`), cambia las 3 constantes `RawAnimation` de `NerathEntity`.

## 2. Compilar
```
gradle wrapper      # una vez
./gradlew build     # jar en build/libs
```
Comprueba `geckolib_version` en `gradle.properties` (4.x para Fabric 1.21.1).

## 3. Probar
`/summon nerath:nerath` o el huevo (pestaña Huevos generadores). Con 2 jugadores: uno atrapado, otro lo mata.
Los operadores (permiso ≥2) conservan sus comandos como salida de emergencia (`/kill @e[type=nerath:nerath]`).

## Cómo funciona
- Vida 100 · nado/persecución 0.8 bloques/tick (`NerathEntity.CHASE_SPEED`) · daño 8 al agarrar + 3 cada 20 ticks
  (tipo de daño propio que ignora armadura, resistencia y cooldown: los valores son exactos).
- El prisionero es **pasajero** de Nerath: el juego ya bloquea movimiento, salto y natación; cámara, picar e interactuar siguen libres.
- Posición del jugador y hitbox siguen el hueso `grab_point` / el cuerpo con una tabla por tick
  (`GrabPath`, generada por `tools/gen_grab_path.py` desde `grab_and_dive`). Servidor y clientes usan la misma tabla.
- Bloqueos: dañar a Nerath (golpes, proyectiles, TNT), perlas/fruta de chorus/carga de viento/tridente, vehículos y monturas,
  comandos, desmontar (sneak, tp, cambio de dimensión → se le devuelve al agarre).
- Liberación segura (a un punto libre) al morir Nerath; sin teletransporte al morir/desconectarse el jugador, cierre del servidor,
  paz/despawn, modo creativo/espectador, o si no se puede volver a montar. Nunca se guarda a un jugador montado.
- Si el agua es poco profunda el descenso se recorta para no meter al jugador ni la hitbox en el fondo.

## Ajustes rápidos
Constantes al inicio de `NerathEntity`; hitbox en `NerathEntities` (si cambias la altura, cambia `GrabPath.BOX_HEIGHT` en el script).
