"""Fail-closed GitHub publication. No deletion, replacement, or automatic write retries."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import urllib.error
import urllib.parse
import urllib.request

import release


def newer(left, right):
    """Stable SemVer comparison; prereleases never participate in latest selection."""
    return tuple(map(int, left.split('.'))) > tuple(map(int, right.split('.')))


def local_files(manifest, directory):
    release.validate_manifest(manifest)
    release.require({a['minecraftVersions'][0] for a in manifest['artifacts']} == set(release.TARGETS),
                    'complete supported-target set is required before publication')
    expected = {a['fileName']: (a['size'], a['sha256']) for a in manifest['artifacts']}
    path = directory / 'manifest.json'
    release.require(release.read_json(path) == manifest, 'local manifest mismatch')
    expected['manifest.json'] = (path.stat().st_size, release.sha256(path))
    release.require({p.name for p in directory.iterdir()} == set(expected), 'unexpected/missing local release files')
    for name, (size, digest) in expected.items():
        p = directory / name
        release.require(p.is_file() and not p.is_symlink() and p.stat().st_size == size
                        and release.sha256(p) == digest, f'local artifact mismatch: {name}')
    return expected


def remote_files(api, release_id, expected):
    assets = api.assets(release_id)
    names = [a['name'] for a in assets]
    release.require(len(names) == len(set(names)), 'duplicate remote assets')
    release.require(set(names) <= set(expected), 'unexpected remote assets; inspect draft manually')
    for asset in assets:
        size, digest = expected[asset['name']]
        release.require(asset['state'] == 'uploaded' and asset['size'] == size,
                        f"remote asset size/state conflict: {asset['name']}")
        data = api.download(asset, size)
        release.require(len(data) == size and hashlib.sha256(data).hexdigest() == digest,
                        f"remote asset SHA-256 conflict: {asset['name']}; release a new version")
    return set(names)


def publish(api, manifest, directory, notes):
    expected = local_files(manifest, directory)
    version, commit = manifest['version'], manifest['sourceCommit']
    prerelease = release.is_prerelease(version)
    tag = f'v{version}'
    release.require(isinstance(notes, str) and notes.strip(), 'release notes are empty')
    api.assert_tag(tag, commit)
    records = api.releases()
    matches = [r for r in records if r['tag_name'] == tag]
    release.require(len(matches) <= 1, 'multiple releases for the same tag')
    record = matches[0] if matches else api.create_draft(tag, commit, prerelease, notes)
    release_id = record['id']
    release.require(record['prerelease'] == prerelease, 'remote prerelease flag conflict')
    present = remote_files(api, release_id, expected)
    if not record['draft']:
        release.require(present == set(expected), 'published release is incomplete; never repair it automatically')
        return 'already-published'
    release.require(record['target_commitish'] == commit and record['body'] == notes,
                    'draft source/notes conflict; inspect it manually')
    for name in sorted(set(expected) - present, key=lambda n: (n == 'manifest.json', n)):
        release.require(api.get_release(release_id)['draft'], 'release became public during upload; stopped')
        api.upload(release_id, directory / name)
    release.require(remote_files(api, release_id, expected) == set(expected), 'draft is incomplete')
    current = api.get_release(release_id)
    release.require(current['draft'] and current['tag_name'] == tag and current['prerelease'] == prerelease
                    and current['target_commitish'] == commit and current['body'] == notes, 'draft changed during validation')
    api.assert_tag(tag, commit)
    latest = not prerelease
    for other in api.releases():
        if other['draft'] or other['prerelease']:
            continue
        candidate = other['tag_name'].removeprefix('v')
        try:
            if not release.is_prerelease(candidate) and newer(candidate, version):
                latest = False
        except ValueError:
            # Unknown published version: do not displace latest automatically.
            latest = False
    api.publish(release_id, 'true' if latest else 'false')
    final = api.get_release(release_id)
    release.require(not final['draft'] and final['prerelease'] == prerelease, 'publication state not confirmed')
    release.require(remote_files(api, release_id, expected) == set(expected), 'published asset set not confirmed')
    return 'published'


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class GitHub:
    """Small standard-library REST boundary, fixed GitHub.com hosts only."""
    def __init__(self, repository, token):
        release.require(repository == '1wairesd/BatClient', 'publication is restricted to the official repository')
        release.require(bool(token), 'GITHUB_TOKEN is required')
        self.base = f'https://api.github.com/repos/{repository}'
        self.upload_base = f'https://uploads.github.com/repos/{repository}'
        self.token = token
        self.opener = urllib.request.build_opener(NoRedirect())

    def request(self, method, url, *, data=None, accept='application/vnd.github+json', limit=release.MAX_JSON):
        parsed = urllib.parse.urlsplit(url)
        release.require(parsed.scheme == 'https' and parsed.hostname in {'api.github.com', 'uploads.github.com'},
                        'untrusted GitHub API URL')
        headers = {'Authorization': f'Bearer {self.token}', 'Accept': accept,
                   'X-GitHub-Api-Version': '2022-11-28', 'User-Agent': 'BatClient-release'}
        if isinstance(data, dict):
            data = json.dumps(data).encode()
            headers['Content-Type'] = 'application/json'
        elif data is not None:
            headers['Content-Type'] = 'application/octet-stream'
        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        try:
            with self.opener.open(req, timeout=60) as response:
                body = response.read(limit + 1)
        except urllib.error.HTTPError as error:
            if method == 'GET' and accept == 'application/octet-stream' and error.code == 302:
                location = error.headers.get('Location', '')
                target = urllib.parse.urlsplit(location)
                release.require(target.scheme == 'https' and target.hostname in {
                    'release-assets.githubusercontent.com', 'objects.githubusercontent.com'}
                    and not target.username and not target.password and target.port in (None, 443),
                    'untrusted asset redirect')
                # Deliberately omit Authorization; signed URL is never printed.
                with self.opener.open(urllib.request.Request(location, headers={'User-Agent': 'BatClient-release'}),
                                      timeout=60) as response:
                    body = response.read(limit + 1)
            else:
                raise ValueError(f'GitHub {method} failed with HTTP {error.code}; rerun only after inspecting state') from None
        except urllib.error.URLError:
            raise ValueError('GitHub network failure; no write retried; inspect release state before rerunning') from None
        release.require(len(body) <= limit, 'GitHub response exceeds size limit')
        return body if accept == 'application/octet-stream' else release.parse_json(body)

    def pages(self, path):
        result = []
        for page in range(1, 101):
            items = self.request('GET', f'{self.base}/{path}?per_page=100&page={page}')
            release.require(isinstance(items, list), 'invalid GitHub collection response')
            result.extend(items)
            if len(items) < 100:
                return result
        raise ValueError('GitHub pagination limit reached; refusing an incomplete view')

    def assert_tag(self, tag, commit):
        ref = self.request('GET', f'{self.base}/git/ref/tags/{urllib.parse.quote(tag, safe="")}')['object']
        for _ in range(5):
            if ref['type'] == 'commit':
                release.require(ref['sha'] == commit, 'remote tag commit mismatch')
                return
            release.require(ref['type'] == 'tag' and re.fullmatch('[0-9a-f]{40}', ref['sha']), 'invalid tag object')
            ref = self.request('GET', f"{self.base}/git/tags/{ref['sha']}")['object']
        raise ValueError('tag nesting exceeds limit')

    def releases(self):
        return self.pages('releases')

    def get_release(self, release_id):
        return self.request('GET', f'{self.base}/releases/{int(release_id)}')

    def assets(self, release_id):
        return self.pages(f'releases/{int(release_id)}/assets')

    def create_draft(self, tag, commit, prerelease, notes):
        return self.request('POST', f'{self.base}/releases', data=dict(tag_name=tag, target_commitish=commit,
            name=f'BatClient {tag}', body=notes, draft=True, prerelease=prerelease, make_latest='false'))

    def upload(self, release_id, path):
        self.request('POST', f'{self.upload_base}/releases/{int(release_id)}/assets?'
                     + urllib.parse.urlencode({'name': path.name}), data=path.read_bytes())

    def download(self, asset, limit):
        return self.request('GET', f"{self.base}/releases/assets/{int(asset['id'])}",
                            accept='application/octet-stream', limit=limit)

    def publish(self, release_id, make_latest):
        self.request('PATCH', f'{self.base}/releases/{int(release_id)}',
                     data={'draft': False, 'make_latest': make_latest})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--directory', type=Path, required=True)
    parser.add_argument('--notes', type=Path, required=True)
    parser.add_argument('--execute', action='store_true', help='Explicitly allow real GitHub writes (CI only)')
    args = parser.parse_args()
    try:
        release.require(args.execute and os.environ.get('GITHUB_ACTIONS') == 'true'
                        and os.environ.get('GITHUB_REF_TYPE') == 'tag', 'real publication requires --execute in a tag workflow')
        manifest = release.read_json(args.directory / 'manifest.json')
        release.require(manifest['sourceCommit'] == os.environ.get('GITHUB_SHA')
                        and 'v' + manifest['version'] == os.environ.get('GITHUB_REF_NAME'), 'CI checkout/tag mismatch')
        release.verify(manifest, release.ROOT, args.directory, args.directory.parent / 'info',
                       os.environ.get('GITHUB_REF_NAME'), os.environ.get('GITHUB_SHA'))
        notes = args.notes.read_text(encoding='utf-8')
        release.require(notes == release.release_notes((release.ROOT / 'CHANGELOG.md').read_text(encoding='utf-8'),
                                                       manifest['version']), 'release notes do not match checkout CHANGELOG')
        api = GitHub(os.environ.get('GITHUB_REPOSITORY'), os.environ.get('GITHUB_TOKEN'))
        print(publish(api, manifest, args.directory, notes))
    except ValueError as error:
        parser.exit(1, f'Publication stopped: {error}. No assets were overwritten.\n')
    except (KeyError, TypeError, OSError):
        # Never print arbitrary upstream payloads, signed asset URLs, or credentials.
        parser.exit(1, 'Publication stopped. No assets were overwritten. Inspect the draft and preceding validation errors.\n')


if __name__ == '__main__':
    main()
