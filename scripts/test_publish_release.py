"""Exercise the publisher against an in-memory GitHub boundary, never the network."""
import copy
import hashlib
from pathlib import Path
import tempfile
import unittest
import io
import urllib.error
from unittest.mock import patch

import release
import publish_release


class GitHubFixture:
    def __init__(self):
        self.records = []
        self.files = {}
        self.next_id = 1
        self.fail_upload = None
        self.corrupt_upload = False
        self.tag_commit = 'a' * 40

    def assert_tag(self, tag, commit):
        release.require(self.tag_commit == commit, 'remote tag commit mismatch')

    def releases(self):
        return copy.deepcopy(self.records)

    def get_release(self, release_id):
        return copy.deepcopy(next(r for r in self.records if r['id'] == release_id))

    def create_draft(self, tag, commit, prerelease, notes):
        r = dict(id=len(self.records) + 1, tag_name=tag, target_commitish=commit,
                 draft=True, prerelease=prerelease, body=notes)
        self.records.append(r)
        self.files[r['id']] = {}
        return copy.deepcopy(r)

    def assets(self, release_id):
        return [dict(id=i, name=n, size=len(b), state='uploaded')
                for n, (i, b) in self.files[release_id].items()]

    def download(self, asset, limit):
        return next(b for files in self.files.values() for i, b in files.values() if i == asset['id'])

    def upload(self, release_id, path):
        if self.fail_upload == path.name:
            raise RuntimeError('simulated interrupted upload')
        if path.name in self.files[release_id]:
            raise AssertionError('publisher tried to replace an asset')
        data = path.read_bytes() + (b'corrupt' if self.corrupt_upload else b'')
        self.files[release_id][path.name] = (self.next_id, data)
        self.next_id += 1

    def publish(self, release_id, make_latest):
        r = next(r for r in self.records if r['id'] == release_id)
        r['draft'] = False
        r['make_latest'] = make_latest


class PublicationTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.directory = Path(self.tmp.name)
        self.manifest = dict(schemaVersion=1, product='batclient', version='1.0.0',
                             sourceCommit='a' * 40, artifacts=[])
        for mc, java in [('1.21.11', 21), ('26.3', 25)]:
            name = f'batclient-1.0.0+mc{mc}.jar'
            data = mc.encode()
            (self.directory / name).write_bytes(data)
            self.manifest['artifacts'].append(dict(fileName=name, minecraftVersions=[mc],
                loader='fabric', minimumLoaderVersion='0.19.2', javaMajor=java,
                dependencies={'fabric-api': '*'}, buildDependencyVersions={'fabricloader': '0.19.2',
                'fabric-api': '1.0.0'}, testedDependencyVersions={}, size=len(data),
                sha256=hashlib.sha256(data).hexdigest()))
        self.write_manifest()
        self.api = GitHubFixture()

    def write_manifest(self):
        (self.directory / 'manifest.json').write_bytes(release.encoded(self.manifest))

    def publish(self):
        return publish_release.publish(self.api, self.manifest, self.directory, '### Added\nReal notes.\n')

    def test_complete_stable_publication_and_idempotent_rerun(self):
        self.assertEqual(self.publish(), 'published')
        self.assertFalse(self.api.records[0]['draft'])
        self.assertEqual(set(self.api.files[1]), {
            'batclient-1.0.0+mc1.21.11.jar', 'batclient-1.0.0+mc26.3.jar', 'manifest.json'})
        self.assertEqual(self.api.records[0]['make_latest'], 'true')
        before = copy.deepcopy(self.api.files)
        self.assertEqual(self.publish(), 'already-published')
        self.assertEqual(self.api.files, before)

    def test_interruption_leaves_draft_and_resume_uploads_only_missing_files(self):
        self.api.fail_upload = 'batclient-1.0.0+mc1.21.11.jar'
        with self.assertRaises(RuntimeError):
            self.publish()
        self.assertTrue(self.api.records[0]['draft'])
        existing = copy.deepcopy(self.api.files[1])
        self.api.fail_upload = None
        self.assertEqual(self.publish(), 'published')
        for name, value in existing.items():
            self.assertEqual(self.api.files[1][name], value)

    def test_changed_published_bytes_are_never_overwritten(self):
        self.publish()
        name = self.manifest['artifacts'][0]['fileName']
        i, data = self.api.files[1][name]
        self.api.files[1][name] = (i, b'x' * len(data))
        before = copy.deepcopy(self.api.files)
        with self.assertRaises(ValueError):
            self.publish()
        self.assertEqual(before, self.api.files)

    def test_missing_published_asset_is_not_repaired(self):
        self.publish()
        self.api.files[1].pop('manifest.json')
        with self.assertRaises(ValueError):
            self.publish()
        self.assertNotIn('manifest.json', self.api.files[1])

    def test_remote_upload_corruption_does_not_publish(self):
        self.api.corrupt_upload = True
        with self.assertRaises(ValueError):
            self.publish()
        self.assertTrue(self.api.records[0]['draft'])

    def test_wrong_tag_is_rejected_before_creation(self):
        self.api.tag_commit = 'b' * 40
        with self.assertRaises(ValueError):
            self.publish()
        self.assertEqual(self.api.records, [])

    def test_extra_local_file_is_rejected_before_creation(self):
        (self.directory / 'foreign.jar').write_bytes(b'bad')
        with self.assertRaises(ValueError):
            self.publish()
        self.assertEqual(self.api.records, [])

    def test_prerelease_never_becomes_latest(self):
        self.manifest['version'] = '1.1.0-rc.1'
        for a in self.manifest['artifacts']:
            old = self.directory / a['fileName']
            a['fileName'] = a['fileName'].replace('1.0.0+', '1.1.0-rc.1+')
            old.rename(self.directory / a['fileName'])
        self.write_manifest()
        self.publish()
        self.assertTrue(self.api.records[0]['prerelease'])
        self.assertEqual(self.api.records[0]['make_latest'], 'false')

    def test_older_stable_does_not_replace_newer_latest(self):
        self.api.records.append(dict(id=9, tag_name='v2.0.0', draft=False, prerelease=False))
        self.publish()
        self.assertEqual(self.api.records[-1]['make_latest'], 'false')

    def test_incomplete_local_manifest_cannot_create_a_partial_release(self):
        removed = self.manifest['artifacts'].pop()
        (self.directory / removed['fileName']).unlink()
        self.write_manifest()
        with self.assertRaises(ValueError):
            self.publish()
        self.assertEqual(self.api.records, [])

    def test_retired_target_cannot_be_published_even_with_matching_metadata_and_bytes(self):
        artifact = copy.deepcopy(self.manifest['artifacts'][0])
        source = self.directory / artifact['fileName']
        artifact['fileName'] = 'batclient-1.0.0+mc1.21.10.jar'
        artifact['minecraftVersions'] = ['1.21.10']
        (self.directory / artifact['fileName']).write_bytes(source.read_bytes())
        self.manifest['artifacts'].append(artifact)
        self.write_manifest()
        with self.assertRaises(ValueError):
            self.publish()
        self.assertEqual(self.api.records, [])

    def test_missing_write_response_is_reconciled_without_replacement(self):
        original = self.api.upload
        def disconnected(release_id, path):
            original(release_id, path)
            raise RuntimeError('response lost after successful upload')
        self.api.upload = disconnected
        with self.assertRaises(RuntimeError):
            self.publish()
        stored = copy.deepcopy(self.api.files[1])
        self.api.upload = original
        self.publish()
        for name, value in stored.items():
            self.assertEqual(self.api.files[1][name], value)

    def test_missing_publish_response_is_reconciled_as_published(self):
        original = self.api.publish
        def disconnected(release_id, make_latest):
            original(release_id, make_latest)
            raise RuntimeError('response lost after successful publication')
        self.api.publish = disconnected
        with self.assertRaises(RuntimeError):
            self.publish()
        self.api.publish = original
        self.assertEqual(self.publish(), 'already-published')

    def test_conflicting_draft_and_extra_remote_file_are_preserved(self):
        self.api.create_draft('v1.0.0', 'b' * 40, False, 'Other notes')
        with self.assertRaises(ValueError):
            self.publish()
        self.assertEqual(self.api.files[1], {})
        self.api.records[0].update(target_commitish='a' * 40, body='### Added\nReal notes.\n')
        self.api.files[1]['foreign.jar'] = (42, b'foreign')
        with self.assertRaises(ValueError):
            self.publish()
        self.assertIn('foreign.jar', self.api.files[1])
        self.assertTrue(self.api.records[0]['draft'])


class TransportTest(unittest.TestCase):
    def test_signed_asset_redirect_does_not_receive_token(self):
        api = publish_release.GitHub('1wairesd/BatClient', 'test-token')
        calls = []
        def open_request(request, timeout):
            calls.append(request)
            if len(calls) == 1:
                raise urllib.error.HTTPError(request.full_url, 302, 'redirect',
                    {'Location': 'https://release-assets.githubusercontent.com/file?signature=test'}, None)
            return io.BytesIO(b'jar')
        with patch.object(api.opener, 'open', side_effect=open_request):
            self.assertEqual(api.download({'id': 1}, 3), b'jar')
        self.assertEqual(calls[0].get_header('Authorization'), 'Bearer test-token')
        self.assertIsNone(calls[1].get_header('Authorization'))

    def test_untrusted_redirect_is_rejected_without_second_request(self):
        api = publish_release.GitHub('1wairesd/BatClient', 'test-token')
        for url in ['http://127.0.0.1/file', 'https://evil.example/file',
                    'https://release-assets.githubusercontent.com.evil.example/file']:
            error = urllib.error.HTTPError('https://api.github.com', 302, 'redirect', {'Location': url}, None)
            with self.subTest(url=url), patch.object(api.opener, 'open', side_effect=error) as boundary:
                with self.assertRaises(ValueError):
                    api.download({'id': 1}, 3)
                self.assertEqual(boundary.call_count, 1)

    def test_oversized_download_and_http_errors_are_not_retried(self):
        api = publish_release.GitHub('1wairesd/BatClient', 'test-token')
        with patch.object(api.opener, 'open', return_value=io.BytesIO(b'too large')):
            with self.assertRaises(ValueError):
                api.download({'id': 1}, 3)
        error = urllib.error.HTTPError('https://api.github.com', 500, 'error', {}, None)
        with patch.object(api.opener, 'open', side_effect=error) as boundary:
            with self.assertRaises(ValueError):
                api.create_draft('v1.0.0', 'a'*40, False, 'Notes')
            self.assertEqual(boundary.call_count, 1)


if __name__ == '__main__':
    unittest.main()
