"""Release contract tests: synthetic JARs, no game execution or public writes."""
import copy
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

import release


class ContractTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.jars = self.root / 'jars'
        self.info = self.root / 'info'
        self.jars.mkdir()
        self.info.mkdir()
        (self.root / 'version.properties').write_text('batclient_version=1.0.0\n')
        (self.root / 'LICENSE').write_bytes(b'MIT License\n')
        (self.root / 'THIRD_PARTY_NOTICES.md').write_bytes(b'Notices\n')
        self.make_jars()

    def make_jars(self, version='1.0.0'):
        for mc, java, loader, api in [
            ('1.21.11', 21, '0.19.2', '0.141.3+1.21.11'),
            ('26.3', 25, '0.20.1', '0.169.0+26.3'),
        ]:
            name = f'batclient-{version}+mc{mc}.jar'
            metadata = dict(schemaVersion=1, id='batclient', name='BatClient',
                            license='MIT', version=version, environment='client',
                            depends={'minecraft': mc, 'java': f'>={java}',
                                     'fabricloader': f'>={loader}', 'fabric-api': '*'})
            with zipfile.ZipFile(self.jars / name, 'w') as jar:
                jar.writestr('fabric.mod.json', json.dumps(metadata))
                jar.writestr('LICENSE_batclient', b'MIT License\n')
                jar.writestr('THIRD_PARTY_NOTICES_batclient', b'Notices\n')
                jar.writestr('com/wairesd/Example.class', b'\xca\xfe\xba\xbe\x00\x00' + (java + 44).to_bytes(2, 'big'))
            info = dict(minecraftVersion=mc, javaMajor=java, version=version,
                        fileName=name, minimumLoaderVersion=loader, requiredDependencies={'fabric-api': '*'},
                        buildDependencyVersions={'fabricloader': loader, 'fabric-api': api})
            (self.info / f'{mc}.json').write_text(json.dumps(info))

    def generate(self, tag='v1.0.0'):
        return release.generate(self.root, self.jars, self.info, tag, 'a' * 40)

    def change_mod(self, key, value):
        path = next(self.jars.glob('*mc1.21.11.jar'))
        with zipfile.ZipFile(path) as jar:
            entries = {i.filename: jar.read(i) for i in jar.infolist()}
        mod = json.loads(entries['fabric.mod.json'])
        mod[key] = value
        entries['fabric.mod.json'] = json.dumps(mod).encode()
        with zipfile.ZipFile(path, 'w') as jar:
            for name, data in entries.items():
                jar.writestr(name, data)

    def test_stable_manifest_has_two_verified_artifacts(self):
        manifest = self.generate()
        self.assertEqual(manifest['version'], '1.0.0')
        self.assertEqual(len(manifest['artifacts']), 2)
        for artifact in manifest['artifacts']:
            data = (self.jars / artifact['fileName']).read_bytes()
            self.assertEqual(artifact['size'], len(data))
            self.assertEqual(artifact['sha256'], hashlib.sha256(data).hexdigest())
            self.assertEqual(artifact['testedDependencyVersions'], {})
        self.assertEqual(manifest['artifacts'][1]['javaMajor'], 25)
        self.assertEqual(manifest['artifacts'][0]['dependencies'], {'fabric-api': '*'})
        release.validate_manifest(manifest)

    def test_prerelease_round_trip(self):
        for p in self.jars.iterdir():
            p.unlink()
        (self.root / 'version.properties').write_text('batclient_version=1.1.0-rc.1')
        self.make_jars('1.1.0-rc.1')
        manifest = self.generate('v1.1.0-rc.1')
        self.assertEqual(manifest['version'], '1.1.0-rc.1')
        self.assertTrue(release.is_prerelease(manifest['version']))
        self.assertFalse(release.is_prerelease('1.0.0'))

    def test_schema_accepts_a_future_target_without_a_schema_change(self):
        manifest = self.generate()
        artifact = copy.deepcopy(manifest['artifacts'][0])
        artifact['minecraftVersions'] = ['1.21.12']
        artifact['fileName'] = 'batclient-1.0.0+mc1.21.12.jar'
        manifest['artifacts'].append(artifact)
        self.assertEqual(release.validate_manifest(manifest)['schemaVersion'], 1)

    def test_tag_mismatch_and_invalid_semver(self):
        for tag in ['v2.0.0', '1.0.0', 'v1.0.0;echo bad']:
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                self.generate(tag)
        for version in ['01.0.0', '1.0', '1.0.0-01', '1.0.0+local', '1.0.0-']:
            with self.subTest(version=version), self.assertRaises(ValueError):
                release.is_prerelease(version)

    def test_missing_jar(self):
        next(self.jars.iterdir()).unlink()
        with self.assertRaisesRegex(ValueError, 'artifact set'):
            self.generate()

    def test_extra_and_wrong_names_and_directories(self):
        for name in ['extra.jar', 'batclient-1.0.0+mc1.21.10.jar', 'batclient-1.0.0+mc26.3-sources.jar', 'notes.txt', 'nested']:
            p = self.jars / name
            p.write_bytes(b'no')
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, 'artifact set'):
                self.generate()
            p.unlink()

    def test_jar_identity_mismatch(self):
        for key, wrong in [('id', 'foreign'), ('name', 'Foreign'), ('license', 'GPL'),
                           ('version', '2.0.0'), ('environment', '*')]:
            self.make_jars()
            self.change_mod(key, wrong)
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.generate()

    def test_jar_requirements_mismatch(self):
        for depends in [dict(minecraft='*', java='>=21', fabricloader='>=0.19.2', **{'fabric-api': '*'}),
                        dict(minecraft='1.21.11', fabricloader='>=0.19.2', **{'fabric-api': '*'}),
                        dict(minecraft='1.21.11', java='>=21', fabricloader='>=0.19.2')]:
            self.make_jars()
            self.change_mod('depends', depends)
            with self.assertRaises(ValueError):
                self.generate()

    def test_corrupt_jar(self):
        next(self.jars.iterdir()).write_bytes(b'not a zip')
        with self.assertRaisesRegex(ValueError, 'JAR'):
            self.generate()

    def test_duplicate_zip_metadata(self):
        p = next(self.jars.iterdir())
        import warnings
        with warnings.catch_warnings():
            warnings.simplefilter('ignore')
            with zipfile.ZipFile(p, 'a') as jar:
                jar.writestr('fabric.mod.json', '{}')
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            self.generate()

    def test_manifest_strictness_and_duplicates(self):
        valid = self.generate()
        for key, value in [('schemaVersion', 2), ('schemaVersion', True), ('product', 'other'),
                           ('sourceCommit', 'HEAD'), ('artifacts', []), ('extra', 1)]:
            manifest = copy.deepcopy(valid)
            manifest[key] = value
            with self.subTest(key=key), self.assertRaises(ValueError):
                release.validate_manifest(manifest)
        manifest = copy.deepcopy(valid)
        manifest['artifacts'].append(copy.deepcopy(manifest['artifacts'][0]))
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            release.validate_manifest(manifest)
        for field, value in [('fileName', '../escape.jar'), ('size', 0), ('sha256', 'z'*64),
                             ('javaMajor', True), ('minecraftVersions', ['*'])]:
            manifest = copy.deepcopy(valid)
            manifest['artifacts'][0][field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                release.validate_manifest(manifest)

    def test_checksum_and_size_must_match_jars(self):
        manifest = self.generate()
        for key, value in [('sha256', '0' * 64), ('size', 1), ('minimumLoaderVersion', '9.0.0')]:
            changed = copy.deepcopy(manifest)
            changed['artifacts'][0][key] = value
            with self.subTest(key=key), self.assertRaises(ValueError):
                release.verify(changed, self.root, self.jars, self.info, 'v1.0.0', 'a'*40)

    def test_changelog_exact_version_preserves_markdown(self):
        changelog = '# Changelog\n\n## [Unreleased]\n\nFuture\n\n## [1.0.0] — planned\n\n### Added\n- **Real**\n\n---\n\n## [0.1.0]\nOld\n\n[1.0.0]: https://example.com\n'
        self.assertEqual(release.release_notes(changelog, '1.0.0'), '### Added\n- **Real**\n')
        with self.assertRaisesRegex(ValueError, 'CHANGELOG'):
            release.release_notes(changelog, '1.0.1')
        self.assertEqual(release.release_notes('## [1.1.0-rc.1]\n\nRC\n', '1.1.0-rc.1'), 'RC\n')
        with self.assertRaises(ValueError):
            release.release_notes('## [1.0.0]\nA\n## [1.0.0]\nB', '1.0.0')

    def test_changelog_reference_links_survive_extraction(self):
        text = '## [Unreleased]\nFuture\n## [1.0.0]\nSee [fix][issue].\n\n[issue]: https://example.com/1\n'
        self.assertIn('[issue]: https://example.com/1', release.release_notes(text, '1.0.0'))

    def test_changelog_headings_in_code_fences_are_not_sections(self):
        text = '## [1.0.0]\nExample:\n```md\n## [9.0.0]\n```\nActual notes.\n## [0.9.0]\nOld\n'
        self.assertIn('Actual notes.', release.release_notes(text, '1.0.0'))
        with self.assertRaises(ValueError):
            release.release_notes('## [1.0.0]\n\n---\n\n[1.0.0]: https://example.com\n', '1.0.0')

    def test_reference_definitions_in_code_examples_are_preserved(self):
        text = '## [1.0.0]\nExample:\n```md\n[example]: https://example.com\n```\n'
        self.assertIn('[example]: https://example.com', release.release_notes(text, '1.0.0'))

    def test_source_only_archive_is_not_a_distribution_jar(self):
        path = self.jars / 'batclient-1.0.0+mc1.21.11.jar'
        with zipfile.ZipFile(path) as jar:
            entries = {i.filename: jar.read(i) for i in jar.infolist() if not i.filename.endswith('.class')}
        with zipfile.ZipFile(path, 'w') as jar:
            for name, data in entries.items():
                jar.writestr(name, data)
        with self.assertRaisesRegex(ValueError, 'bytecode'):
            self.generate()

    def test_build_loader_cannot_be_below_declared_minimum(self):
        info_path = self.info / '1.21.11.json'
        info = json.loads(info_path.read_text())
        info['minimumLoaderVersion'] = '9.0.0'
        info['requiredDependencies'] = {'fabric-api': '*'}
        info_path.write_text(json.dumps(info))
        with self.assertRaises(ValueError):
            self.generate()

    def test_isolated_ci_artifacts_are_assembled_without_name_collisions(self):
        incoming = self.root / 'incoming'
        for mc in ['1.21.11', '26.3']:
            target = incoming / ('target-' + mc)
            (target / 'jars').mkdir(parents=True)
            (target / 'info').mkdir()
            name = f'batclient-1.0.0+mc{mc}.jar'
            (target / 'jars' / name).write_bytes((self.jars / name).read_bytes())
            (target / 'info' / f'{mc}.json').write_bytes((self.info / f'{mc}.json').read_bytes())
        release.assemble(incoming, self.root / 'assembled')
        self.assertEqual(len(list((self.root / 'assembled/jars').iterdir())), 2)
        extra = incoming / 'target-foreign'
        extra.mkdir()
        with self.assertRaises(ValueError):
            release.assemble(incoming, self.root / 'rejected')

    def test_metadata_json_duplicate_keys_and_nonfinite_numbers_are_rejected(self):
        for data in [b'{"schemaVersion":1,"schemaVersion":2}', b'{"size":NaN}', b'{invalid']:
            with self.subTest(data=data), self.assertRaises(ValueError):
                release.parse_json(data)

    def test_missing_notices_and_unsafe_zip_entry_are_rejected(self):
        path = self.jars / 'batclient-1.0.0+mc1.21.11.jar'
        for missing in ['LICENSE_batclient', 'THIRD_PARTY_NOTICES_batclient']:
            self.make_jars()
            with zipfile.ZipFile(path) as jar:
                entries = {i.filename: jar.read(i) for i in jar.infolist() if i.filename != missing}
            with zipfile.ZipFile(path, 'w') as jar:
                for name, data in entries.items():
                    jar.writestr(name, data)
            with self.subTest(missing=missing), self.assertRaises(ValueError):
                self.generate()
        self.make_jars()
        with zipfile.ZipFile(path, 'a') as jar:
            jar.writestr('../outside', b'bad')
        with self.assertRaises(ValueError):
            self.generate()


if __name__ == '__main__':
    unittest.main()
