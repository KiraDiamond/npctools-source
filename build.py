from hashlib import sha1
import json
import os
from pathlib import Path
import shutil
import subprocess
from urllib.request import urlopen
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parent
BUILD = ROOT / 'build'
LIBRARIES = BUILD / 'libraries'
MOD = json.loads((ROOT / 'resources/fabric.mod.json').read_text(encoding='utf-8'))
MINECRAFT = MOD['depends']['minecraft']
LOADER = MOD['depends']['fabricloader'].removeprefix('>=')
ARTIFACT = BUILD / f"npc-tools-{MOD['version']}+{MINECRAFT}.jar"


def read_json(url):
    with urlopen(url, timeout=60) as response:
        return json.load(response)


def download(url, path, checksum=None):
    if path.is_file() and (not checksum or sha1(path.read_bytes()).hexdigest() == checksum):
        return path
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix('.download')
    with urlopen(url, timeout=60) as response, temporary.open('wb') as target:
        shutil.copyfileobj(response, target)
    if checksum and sha1(temporary.read_bytes()).hexdigest() != checksum:
        raise ValueError(f'Checksum mismatch for {path.name}')
    temporary.replace(path)
    return path


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True, cwd=ROOT)


def classpath(paths):
    return os.pathsep.join(map(str, paths))


def main():
    versions = read_json('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json')
    version = next(entry for entry in versions['versions'] if entry['id'] == MINECRAFT)
    minecraft = read_json(version['url'])
    client = minecraft['downloads']['client']
    official = download(client['url'], LIBRARIES / f'minecraft-{MINECRAFT}-client.jar', client['sha1'])
    dependencies = {}
    for library in minecraft['libraries']:
        group, name, _ = library['name'].split(':')[:3]
        if (group, name) in {('com.google.code.gson', 'gson'), ('com.mojang', 'brigadier'), ('com.mojang', 'datafixerupper'),
                             ('it.unimi.dsi', 'fastutil'), ('org.lwjgl', 'lwjgl-glfw')}:
            artifact = library['downloads']['artifact']
            if 'natives-' not in artifact['path']:
                dependencies[name] = download(artifact['url'], LIBRARIES / artifact['path'], artifact['sha1'])

    fabric = read_json(f'https://meta.fabricmc.net/v2/versions/loader/{MINECRAFT}/{LOADER}/profile/json')
    for library in fabric['libraries']:
        group, name, version = library['name'].split(':')
        path = f"{group.replace('.', '/')}/{name}/{version}/{name}-{version}.jar"
        dependencies[name] = download(library['url'] + path, LIBRARIES / path)

    classes = BUILD / 'classes'
    remapped = BUILD / f'minecraft-{MINECRAFT}-intermediary.jar'
    if not remapped.exists():
        with ZipFile(dependencies['intermediary']) as intermediary:
            mappings = intermediary.extract('mappings/mappings.tiny', BUILD)
        temporary = remapped.with_suffix('.tmp.jar')
        temporary.unlink(missing_ok=True)
        run('java', '--class-path', classpath(dependencies.values()), ROOT / 'tools/LocalClientRemap.java',
            official, mappings, temporary)
        temporary.replace(remapped)
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    run('javac', '--release', '21', '-encoding', 'UTF-8', '-proc:none',
        '-cp', classpath([remapped, *dependencies.values()]), '-d', classes,
        *sorted((ROOT / 'src').rglob('*.java')))
    run('jar', '--create', '--file', ARTIFACT, '-C', classes, '.', '-C', ROOT / 'resources', '.')
    print(ARTIFACT)


if __name__ == '__main__':
    main()
