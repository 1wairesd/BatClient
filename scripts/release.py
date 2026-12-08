"""BatClient release contract. Python 3.11+, standard library only.

Reads ZIP entries without extracting or executing them. Gradle exports build inputs;
JAR metadata is authoritative for runtime requirements, not runtime test evidence.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import struct
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
TARGETS = ('1.21.10', '1.21.11', '26.3')
SEMVER = re.compile(r'(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?')
MAX_JAR = 128 * 1024 * 1024
MAX_JSON = 1024 * 1024
MAX_EXPANDED = 256 * 1024 * 1024


def require(condition, message):
    if not condition:
        raise ValueError(message)


def is_prerelease(version):
    require(isinstance(version, str), 'version must be a string')
    match = SEMVER.fullmatch(version)
    require(match is not None, f'invalid release SemVer: {version!r} (build metadata is not supported)')
    pre = match.group(4)
    require(not pre or all(not p.isdigit() or p == '0' or not p.startswith('0') for p in pre.split('.')),
            'numeric prerelease identifiers must not have leading zeroes')
    return pre is not None


def read_version(root):
    values = re.findall(r'^batclient_version=([^\r\n]+)$', (root / 'version.properties').read_text('utf-8'), re.M)
    require(len(values) == 1, 'expected one batclient_version in version.properties')
    version = values[0]
    is_prerelease(version)
    return version


def version_from(root, tag):
    version = read_version(root)
    require(tag == f'v{version}', 'Git tag does not match version.properties')
    return version


def _pairs(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f'duplicate JSON key: {key}')
        result[key] = value
    return result


def parse_json(data):
    require(len(data) <= MAX_JSON, 'JSON exceeds metadata size limit')
    try:
        return json.loads(data, object_pairs_hook=_pairs,
                          parse_constant=lambda value: require(False, f'invalid JSON constant: {value}'))
    except (UnicodeError, json.JSONDecodeError, RecursionError) as exc:
        raise ValueError('invalid JSON metadata') from exc


def read_json(path):
    require(path.is_file() and not path.is_symlink() and path.stat().st_size <= MAX_JSON,
            f'invalid metadata file: {path.name}')
    return parse_json(path.read_bytes())


def encoded(value):
    return (json.dumps(value, indent=2, ensure_ascii=True) + '\n').encode('utf-8')


def sha256(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def keys(obj, expected, label):
    require(isinstance(obj, dict) and set(obj) == set(expected.split()), f'invalid {label} fields')


def dependency_map(obj):
    require(isinstance(obj, dict), 'dependencies must be an object')
    for name, value in obj.items():
        require(re.fullmatch(r'[a-z][a-z0-9_-]{0,63}', name) is not None, 'invalid dependency ID')
        require(isinstance(value, str) and 0 < len(value) <= 128 and not any(ord(c) < 32 for c in value),
                'invalid dependency constraint/version')


def validate_manifest(manifest):
    """Strict schema-v1 validator, plus cross-field invariants beyond JSON Schema."""
    keys(manifest, 'schemaVersion product version sourceCommit artifacts', 'manifest')
    require(type(manifest['schemaVersion']) is int and manifest['schemaVersion'] == 1,
            'unsupported schemaVersion; do not distribute this release')
    require(manifest['product'] == 'batclient', 'invalid product')
    is_prerelease(manifest['version'])
    require(isinstance(manifest['sourceCommit'], str) and re.fullmatch(r'[0-9a-f]{40}', manifest['sourceCommit']),
            'sourceCommit must be a full Git SHA-1')
    artifacts = manifest['artifacts']
    require(isinstance(artifacts, list) and 0 < len(artifacts) <= 100, 'invalid artifacts')
    seen = set()
    seen_mc = set()
    for a in artifacts:
        keys(a, 'fileName minecraftVersions loader minimumLoaderVersion javaMajor dependencies '
                'buildDependencyVersions testedDependencyVersions size sha256', 'artifact')
        name = a['fileName']
        require(isinstance(name, str) and name not in seen, 'invalid or duplicate artifact')
        seen.add(name)
        mc = a['minecraftVersions']
        require(isinstance(mc, list) and len(mc) == 1 and isinstance(mc[0], str)
                and re.fullmatch(r'[0-9]+(?:\.[0-9]+){1,2}', mc[0]), 'invalid minecraftVersions')
        require(mc[0] not in seen_mc, 'duplicate Minecraft artifact')
        seen_mc.add(mc[0])
        require(name == f"batclient-{manifest['version']}+mc{mc[0]}.jar", 'invalid fileName')
        require(a['loader'] == 'fabric', 'unsupported loader')
        require(isinstance(a['minimumLoaderVersion'], str) and re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', a['minimumLoaderVersion']),
                'invalid minimumLoaderVersion')
        require(type(a['javaMajor']) is int and 8 <= a['javaMajor'] <= 99, 'invalid javaMajor')
        require(type(a['size']) is int and 0 < a['size'] <= MAX_JAR, 'invalid artifact size')
        require(isinstance(a['sha256'], str) and re.fullmatch(r'[0-9a-f]{64}', a['sha256']), 'invalid sha256')
        for field in ('dependencies', 'buildDependencyVersions', 'testedDependencyVersions'):
            dependency_map(a[field])
        require('fabric-api' in a['dependencies'], 'missing Fabric API requirement')
        require(set(a['buildDependencyVersions']) == {'fabricloader', 'fabric-api'}, 'missing build dependency versions')
        require(all(a['buildDependencyVersions'].get(k) == v for k, v in a['testedDependencyVersions'].items()),
                'runtime-tested versions must refer to the distributed build dependencies')
    return manifest


def inspect_jar(path, info, root, version):
    require(path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= MAX_JAR, 'invalid JAR size/type')
    try:
        with zipfile.ZipFile(path) as jar:
            entries = jar.infolist()
            require(len(entries) <= 20000, 'too many JAR entries')
            names = [e.filename for e in entries]
            require(any(n.endswith('.class') for n in names), 'distribution JAR has no bytecode')
            require(len(names) == len(set(names)), 'duplicate JAR entry')
            require(sum(e.file_size for e in entries) <= MAX_EXPANDED, 'expanded JAR exceeds size limit')
            for entry in entries:
                name = entry.filename
                require('\\' not in name and not name.startswith('/') and ':' not in name
                        and '..' not in PurePosixPath(name).parts, 'unsafe JAR entry name')
                require(not entry.flag_bits & 1, 'encrypted JAR entry')
                # CRC-check every bounded entry without extracting it.
                with jar.open(entry) as stream:
                    total = 0
                    prefix = stream.read(8)
                    total += len(prefix)
                    while block := stream.read(65536):
                        total += len(block)
                        require(total <= entry.file_size, 'JAR entry size mismatch')
                    require(total == entry.file_size, 'JAR entry size mismatch')
                if name.endswith('.class'):
                    require(len(prefix) == 8 and prefix[:4] == b'\xca\xfe\xba\xbe', 'invalid class header')
                    require(struct.unpack('>H', prefix[6:8])[0] <= info['javaMajor'] + 44,
                            'JAR bytecode requires a newer Java')
            require('fabric.mod.json' in names, 'missing fabric.mod.json in JAR')
            require(jar.getinfo('fabric.mod.json').file_size <= MAX_JSON, 'JAR metadata exceeds size limit')
            mod = parse_json(jar.read('fabric.mod.json'))
            require(isinstance(mod, dict), 'invalid fabric.mod.json')
            for key, value in dict(schemaVersion=1, id='batclient', version=version, name='BatClient',
                                   license='MIT', environment='client').items():
                require(type(mod.get(key)) is type(value) and mod.get(key) == value, f'JAR {key} mismatch')
            loader = info['minimumLoaderVersion']
            expected = {'minecraft': info['minecraftVersion'], 'java': f">={info['javaMajor']}",
                        'fabricloader': f'>={loader}', **info['requiredDependencies']}
            require(mod.get('depends') == expected, 'JAR dependency/compatibility mismatch')
            for entry, source in [('LICENSE_batclient', 'LICENSE'),
                                  ('THIRD_PARTY_NOTICES_batclient', 'THIRD_PARTY_NOTICES.md')]:
                require(entry in names and jar.getinfo(entry).file_size <= MAX_JSON, f'missing/oversized {entry} in JAR')
                # Git checkout line endings may differ between platforms.
                require(jar.read(entry).replace(b'\r\n', b'\n') == (root / source).read_bytes().replace(b'\r\n', b'\n'),
                        f'JAR {entry} content mismatch')
    except (zipfile.BadZipFile, RuntimeError, EOFError, NotImplementedError, OSError) as exc:
        raise ValueError(f'invalid JAR: {path.name}') from exc
    return mod


def generate(root, jars, info_dir, tag, commit):
    version = version_from(root, tag)
    require(isinstance(commit, str) and re.fullmatch(r'[0-9a-f]{40}', commit), 'invalid source commit')
    expected_names = {f'batclient-{version}+mc{mc}.jar' for mc in TARGETS}
    require({p.name for p in jars.iterdir()} - {'manifest.json'} == expected_names, 'release artifact set mismatch')
    require({p.name for p in info_dir.iterdir()} == {f'{mc}.json' for mc in TARGETS}, 'build metadata set mismatch')
    artifacts = []
    for mc in TARGETS:
        info = read_json(info_dir / f'{mc}.json')
        keys(info, 'minecraftVersion javaMajor version fileName minimumLoaderVersion '
                   'requiredDependencies buildDependencyVersions', 'build metadata')
        name = f'batclient-{version}+mc{mc}.jar'
        require(info['minecraftVersion'] == mc and info['version'] == version and info['fileName'] == name,
                'Gradle build metadata mismatch')
        require(type(info['javaMajor']) is int and 8 <= info['javaMajor'] <= 99, 'Gradle Java mismatch')
        dependency_map(info['buildDependencyVersions'])
        require(set(info['buildDependencyVersions']) == {'fabricloader', 'fabric-api'}, 'Gradle dependencies mismatch')
        dependency_map(info['requiredDependencies'])
        require(set(info['requiredDependencies']) == {'fabric-api'}, 'Gradle required dependencies mismatch')
        minimum = info['minimumLoaderVersion']
        require(isinstance(minimum, str) and re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', minimum),
                'invalid Gradle minimum Loader version')
        build_loader = info['buildDependencyVersions']['fabricloader']
        require(re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', build_loader)
                and tuple(map(int, build_loader.split('.'))) >= tuple(map(int, minimum.split('.'))),
                'build Loader is below declared minimum')
        path = jars / name
        mod = inspect_jar(path, info, root, version)
        artifacts.append(dict(fileName=name, minecraftVersions=[mc], loader='fabric',
                              minimumLoaderVersion=mod['depends']['fabricloader'][2:], javaMajor=info['javaMajor'],
                              dependencies={'fabric-api': mod['depends']['fabric-api']},
                              buildDependencyVersions=info['buildDependencyVersions'], testedDependencyVersions={},
                              size=path.stat().st_size, sha256=sha256(path)))
    return validate_manifest(dict(schemaVersion=1, product='batclient', version=version,
                                  sourceCommit=commit, artifacts=artifacts))


def verify(manifest, root, jars, info, tag, commit):
    validate_manifest(manifest)
    require(manifest == generate(root, jars, info, tag, commit), 'manifest differs from final JARs/build metadata')


def release_notes(changelog, version):
    is_prerelease(version)
    # Section headings inside fenced Markdown examples are ordinary text.
    headings, refs, reference_offsets = [], {}, set()
    fence = None
    offset = 0
    for line in changelog.splitlines(keepends=True):
        marker = re.match(r'^ {0,3}(`{3,}|~{3,})', line)
        if marker:
            token = marker.group(1)
            if fence is None:
                fence = token
            elif token[0] == fence[0] and len(token) >= len(fence) and not line[marker.end():].strip():
                fence = None
        elif fence is None:
            heading = re.match(r'^## \[([^\]\r\n]+)\][^\r\n]*', line)
            if heading:
                headings.append((heading.group(1), offset, offset + len(line)))
            ref = re.match(r'^\[([^\]\n]+)\]:\s+.+', line)
            if ref:
                refs[ref.group(1).lower()] = line.rstrip('\r\n')
                reference_offsets.add(offset)
        offset += len(line)
    matching = [i for i, h in enumerate(headings) if h[0] == version]
    require(len(matching) == 1, f'CHANGELOG must contain exactly one [{version}] section')
    i = matching[0]
    body = changelog[headings[i][2]:headings[i+1][1] if i+1 < len(headings) else len(changelog)]
    offset, kept = headings[i][2], []
    for line in body.splitlines(keepends=True):
        if offset not in reference_offsets:
            kept.append(line)
        offset += len(line)
    body = ''.join(kept).strip()
    body = re.sub(r'\n*---\s*$', '', body).strip()
    require(any(line.strip() and not re.fullmatch(r'[-*_\s]+', line)
                and not line.startswith('#') for line in body.splitlines()), f'empty CHANGELOG section for {version}')
    used = {label.lower() for label in re.findall(r'\[([^\]\n]+)\]', body)}
    definitions = [text for label, text in refs.items() if label in used]
    return body + ('\n\n' + '\n'.join(definitions) if definitions else '') + '\n'


def project_for(root, mc):
    require(mc in TARGETS, 'unknown build target')
    return root / ('minecraft-26' if mc == '26.3' else 'minecraft-1.21/mc' + mc.replace('.', ''))


def stage_target(root, destination, mc):
    require(not destination.exists(), 'staging directory exists; choose a fresh directory')
    project = project_for(root, mc)
    info_path = project / 'build/release' / f'{mc}.json'
    info = read_json(info_path)
    version = read_version(root)
    name = f'batclient-{version}+mc{mc}.jar'
    require(info['fileName'] == name and info['minecraftVersion'] == mc and info['version'] == version,
            'build target metadata mismatch')
    inspect_jar(project / 'build/libs' / name, info, root, version)
    (destination / 'jars').mkdir(parents=True)
    (destination / 'info').mkdir()
    shutil.copyfile(project / 'build/libs' / name, destination / 'jars' / name)
    shutil.copyfile(info_path, destination / 'info' / f'{mc}.json')


def assemble(incoming, destination):
    require(not destination.exists(), 'staging directory exists; choose a fresh directory')
    require({p.name for p in incoming.iterdir()} == {'target-' + mc for mc in TARGETS}, 'CI artifact set mismatch')
    for mc in TARGETS:
        target = incoming / ('target-' + mc)
        require(not target.is_symlink() and {p.name for p in target.iterdir()} == {'jars', 'info'}, 'invalid CI artifact layout')
        require({p.name for p in (target / 'info').iterdir()} == {mc + '.json'}, 'invalid CI metadata set')
        info = read_json(target / 'info' / (mc + '.json'))
        name = info['fileName']
        require(isinstance(name, str) and re.fullmatch(r'batclient-[0-9A-Za-z.-]+\+mc[0-9.]+\.jar', name), 'unsafe CI fileName')
        require(info['minecraftVersion'] == mc and {p.name for p in (target / 'jars').iterdir()} == {name}, 'invalid CI JAR set')
        for folder, filename in [('jars', name), ('info', mc + '.json')]:
            source = target / folder / filename
            require(source.is_file() and not source.is_symlink(), 'invalid CI file type')
            output = destination / folder / filename
            output.parent.mkdir(parents=True, exist_ok=True)
            require(not output.exists(), 'duplicate CI artifact')
            shutil.copyfile(source, output)


def collect(root, destination):
    """Stage only the exact Gradle-declared distribution JAR, never a glob."""
    require(not destination.exists(), 'staging directory exists; choose a fresh directory')
    sources = [project_for(root, mc) for mc in TARGETS]
    destination.mkdir(parents=True)
    (destination / 'jars').mkdir()
    (destination / 'info').mkdir()
    for mc, project in zip(TARGETS, sources):
        info_path = project / 'build/release' / f'{mc}.json'
        info = read_json(info_path)
        name = info.get('fileName')
        require(isinstance(name, str) and re.fullmatch(r'batclient-[0-9A-Za-z.-]+\+mc[0-9.]+\.jar', name), 'unsafe Gradle fileName')
        shutil.copyfile(project / 'build/libs' / name, destination / 'jars' / name)
        shutil.copyfile(info_path, destination / 'info' / f'{mc}.json')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', choices=['preflight', 'check-version', 'stage-target', 'assemble', 'collect', 'generate', 'verify', 'notes'])
    parser.add_argument('--root', type=Path, default=ROOT)
    parser.add_argument('--directory', type=Path, default=Path('build/release'))
    parser.add_argument('--tag', default=os.environ.get('GITHUB_REF_NAME'))
    parser.add_argument('--commit', default=os.environ.get('GITHUB_SHA'))
    parser.add_argument('--output', type=Path)
    parser.add_argument('--incoming', type=Path)
    parser.add_argument('--minecraft', choices=TARGETS)
    args = parser.parse_args()
    try:
        if args.command == 'preflight':
            version = read_version(args.root)
            release_notes((args.root / 'CHANGELOG.md').read_text('utf-8'), version)
            print(f'Validated version/changelog: {version}')
        elif args.command == 'stage-target':
            stage_target(args.root, args.directory, args.minecraft)
        elif args.command == 'assemble':
            require(args.incoming is not None, '--incoming is required')
            assemble(args.incoming, args.directory)
        elif args.command == 'collect':
            collect(args.root, args.directory)
        elif args.command == 'check-version':
            print(version_from(args.root, args.tag))
        elif args.command == 'notes':
            notes = release_notes((args.root / 'CHANGELOG.md').read_text('utf-8'), version_from(args.root, args.tag))
            require(args.output is not None, '--output is required for notes')
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(notes, encoding='utf-8', newline='\n')
        else:
            head = subprocess.run(['git', '-C', str(args.root), 'rev-parse', 'HEAD'],
                                  check=True, capture_output=True, text=True).stdout.strip()
            require(args.commit == head, '--commit must match the checkout HEAD')
            jars, info = args.directory / 'jars', args.directory / 'info'
            manifest_path = jars / 'manifest.json'
            if args.command == 'generate':
                manifest = generate(args.root, jars, info, args.tag, args.commit)
                manifest_path.write_bytes(encoded(manifest))
            else:
                verify(read_json(manifest_path), args.root, jars, info, args.tag, args.commit)
            print(f'{args.command}: verified three BatClient JARs')
    except (ValueError, OSError, KeyError, TypeError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f'Release contract error: {exc}\n')


if __name__ == '__main__':
    main()
