"""Local-only, redacted Gitleaks scan of files intended for Git (Python stdlib)."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import uuid


def template_is_names_only(content):
    lines = content.splitlines()
    return bool(lines) and all(re.fullmatch(r'[A-Z][A-Z0-9_]*=', line) for line in lines)


def private_path(name):
    path = Path(name)
    return (path.name == '.env' or path.name.startswith('.env.') and path.name != '.env.example'
            or path.suffix.lower() in {'.key', '.p12', '.pfx', '.jks', '.keystore'}
            or any(part in {'.certs', '.idea', '.run'} for part in path.parts))


def run_scan(executable, *args):
    return subprocess.run([executable, *args, '--redact=100', '--no-banner'], check=False).returncode


def self_test(executable):
    assert template_is_names_only('POSTGRES_USER=\nPOSTGRES_PASSWORD=\n')
    name = 'PASS' + 'WORD'
    for invalid in ('', f'{name}=fixture', f'# comment\n{name}=', f' {name}=', f'{name}= '):
        assert not template_is_names_only(invalid)
    assert private_path('nested/.env.local')
    assert private_path('.run/local.xml')
    assert private_path('local/server.keystore')
    assert not private_path('frontend/.env.example')
    assert not private_path('infra/public.crt')
    with tempfile.TemporaryDirectory(prefix='notify-scanner-selftest-') as directory:
        # Assemble an intentionally synthetic token, never commit it or print it.
        marker = 'ghp_' + uuid.uuid4().hex + uuid.uuid4().hex[:4]
        key = 'github_' + 'token'
        Path(directory, 'synthetic.txt').write_text(f'{key} = {marker}', encoding='utf-8')
        result = subprocess.run([executable, 'dir', directory, '--redact=100', '--no-banner'],
                                capture_output=True, text=True, check=False)
        assert result.returncode == 1, 'Scanner did not detect the synthetic credential'
        assert marker not in result.stdout + result.stderr, 'Scanner output was not redacted'
    print('PASS: template/private-file policy tests and synthetic scanner detection/redaction')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gitleaks', default='gitleaks')
    parser.add_argument('--history', action='store_true')
    parser.add_argument('--self-test', action='store_true')
    args = parser.parse_args()
    executable = shutil.which(args.gitleaks)
    if not executable:
        parser.error('Install Gitleaks 8.30.1 or supply --gitleaks <executable>')
    root = Path(subprocess.check_output(['git', 'rev-parse', '--show-toplevel'], text=True).strip())
    names = subprocess.check_output(['git', '-C', str(root), 'ls-files', '--cached', '--others',
                                     '--exclude-standard', '-z']).decode().split('\0')
    names = sorted(set(name for name in names if name and (root / name).is_file()))
    failures = []
    for name in names:
        if private_path(name):
            failures.append(f'{name}: private file must not be tracked')
        if Path(name).name == '.env.example' and not template_is_names_only(
                (root / name).read_text(encoding='utf-8')):
            failures.append(f'{name}: example must contain variable names with empty assignments only')
    if failures:
        print('\n'.join(failures))
        return 1
    if args.self_test:
        self_test(executable)
    with tempfile.TemporaryDirectory(prefix='notify-secret-snapshot-') as directory:
        for name in names:
            source = root / name
            if source.is_symlink():
                raise RuntimeError(f'Review symlink before scanning: {name}')
            destination = Path(directory, name)
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, destination)
        result = run_scan(executable, 'dir', directory)
    if result:
        return result
    print(f'PASS: {len(names)} tracked/intended files scanned; templates and private-file policy valid')
    if args.history:
        return run_scan(executable, 'git', str(root), '--log-opts=--all')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
