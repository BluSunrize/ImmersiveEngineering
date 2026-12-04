#!/usr/bin/env python3
"""Create Russian release notes from the actual built filenames and commit."""
import os
import pathlib
import re
import subprocess

branch = os.environ['BRANCH']
commit = os.environ['COMMIT']
run_id = os.environ['RUN_ID']
run_attempt = os.environ['RUN_ATTEMPT']
files = sorted(pathlib.Path('release-jars').glob('*.jar'))
if not files:
    raise SystemExit('No release JARs found')
subject = subprocess.check_output(['git', 'log', '-1', '--format=%s', commit], text=True).strip()
subject = ' '.join(subject.split())
if branch == '1.7.10':
    clients = [p.name for p in files if p.name.endswith('-client.jar')]
    servers = [p.name for p in files if p.name.endswith('-server.jar')]
    if len(clients) != 1 or len(servers) != 1:
        raise SystemExit('Expected exactly one client JAR and one server JAR')
    match = re.fullmatch(r'ImmersiveEngineering-v(.+)-client\.jar', clients[0])
    if not match or servers[0] != 'ImmersiveEngineering-v' + match.group(1) + '-server.jar':
        raise SystemExit('Client and server release versions do not match')
    version = match.group(1)
    title = 'Immersive Engineering — v{} (Minecraft 1.7.10)'.format(version)
    body = '''**Immersive Engineering {version} для Minecraft 1.7.10.**

Релиз содержит клиентскую и серверную сборки из общей базы исходников. Устанавливайте только один JAR на каждой стороне.

## Внесённые изменения

Последний коммит сборки: {subject} (`{short}`).

## Установка

1. Установите Minecraft 1.7.10 и совместимый Forge (сборка использует Forge 10.13.4.1614).
2. На клиенте поместите `{client}` в папку `mods`.
3. На сервере поместите `{server}` в папку `mods` вместо клиентского JAR.
4. Установите на сервер [EventHelper](https://github.com/Max-Haswell/EventHelper/releases). Клиентская сборка не требует EventHelper.
5. Удалите предыдущие версии Immersive Engineering из соответствующих папок `mods` и перезапустите клиент и сервер.

## Проверка и ограничения

Обе сборки прошли компиляцию и проверку метаданных в GitHub Actions. Запуск в игре и на сервере автоматически не проверяется. Перед обновлением рабочего сервера сделайте резервную копию мира и проверьте сборку на тестовом сервере.

Коммит: `{commit}`. Сборка: `{run_id}.{attempt}`.
'''.format(version=version, subject=subject, short=commit[:7], client=clients[0], server=servers[0], commit=commit, run_id=run_id, attempt=run_attempt)
else:
    if len(files) != 1:
        raise SystemExit('Expected exactly one Minecraft 1.12.2 JAR')
    title = 'Immersive Engineering — Minecraft 1.12.2 (сборка {})'.format(run_id)
    body = '''**Immersive Engineering для Minecraft 1.12.2.**

## Внесённые изменения

Последний коммит сборки: {subject} (`{short}`).

## Установка

Установите Minecraft 1.12.2 и совместимый Forge, затем поместите `{jar}` в папку `mods` и удалите предыдущую версию мода.

## Проверка и ограничения

Сборка прошла компиляцию в GitHub Actions. Запуск в игре и на сервере автоматически не проверяется. Перед обновлением сделайте резервную копию мира.

Коммит: `{commit}`. Сборка: `{run_id}.{attempt}`.
'''.format(subject=subject, short=commit[:7], jar=files[0].name, commit=commit, run_id=run_id, attempt=run_attempt)
pathlib.Path('release-jars/RELEASE_NOTES.md').write_text(body, encoding='utf-8')
print(title)
