# Measurements

Numbers measured on the Pi, kept over time so releases can be compared: startup time, memory,
disk use and the like. One file per topic, one table row per measurement, newest last.

Only numbers and what they were measured on. No user data, hostnames, addresses or tokens: this
repo is public.

## Topics

| File | What it tracks |
|---|---|
| [`backend.md`](backend.md) | Backend startup time and memory per release |

Add a file when a new kind of number comes up (for example telemetry disk use, `telemetry.md`),
and list it here.

## How to measure

Run on the Pi, from `~/training-tracking`. `COMPOSE` stands for
`docker compose -f deploy/docker-compose.pi.yml --env-file deploy/.env`.

- **Backend startup:** `$COMPOSE logs backend | grep "Started TrackingBackendApplication"`. Note
  both numbers: "in … seconds" (Spring's startup) and "process running for …" (the whole JVM).
- **Container memory:** `docker stats --no-stream`; the `MEM USAGE` column of the container. If it
  shows `0B / 0B`, the kernel's memory cgroup is off; read the process instead:
  `ps -o rss= -p "$(docker inspect -f '{{.State.Pid}}' <container>)"` (KiB).
- **Telemetry disk use:** `sudo du -sh /srv/observability/data/*`.
