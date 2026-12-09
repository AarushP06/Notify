"""Build and verify NTF-5 in an isolated Compose project; never load the local .env."""
import argparse
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import uuid


def available_port():
    with socket.socket() as connection:
        connection.bind(('127.0.0.1', 0))
        return connection.getsockname()[1]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--skip-build', action='store_true', help='Reuse this runner\'s existing image')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    npm = shutil.which('npm.cmd' if os.name == 'nt' else 'npm')
    if not npm:
        parser.error('npm is required')
    project = 'notify-ntf5-' + uuid.uuid4().hex[:8]
    marker = 'ntf5-backend-' + uuid.uuid4().hex
    forbidden = 'ntf5-forbidden-vite-' + uuid.uuid4().hex
    env = {key: value for key, value in os.environ.items()
           if not key.startswith(('POSTGRES_', 'AUTH0_', 'VITE_', 'APP_', 'HTTPS_', 'PUBLIC_',
                                  'COMPOSE_', 'HSTS_', 'TLS_', 'DB_', 'E2E_'))}
    env.update(POSTGRES_DB='notify', POSTGRES_USER='ntf5_isolated', POSTGRES_PASSWORD=marker,
               APP_PORT=str(available_port()), HTTPS_PORT=str(available_port()),
               E2E_BACKEND_SECRET_MARKER=marker, VITE_POSTGRES_PASSWORD=forbidden,
               VITE_AUTH0_CLIENT_SECRET=forbidden)
    for name, default in [('TLS_CERT_FILE', '.certs/localhost.pem'),
                          ('TLS_KEY_FILE', '.certs/localhost-key.pem')]:
        env[name] = str(Path(os.environ.get(name, root / default)).resolve())
        if not Path(env[name]).is_file():
            parser.error(f'{name} must point to an existing trusted localhost PEM file')
    env['E2E_HTTP_ORIGIN'] = 'http://localhost:' + env['APP_PORT']
    env['E2E_HTTPS_ORIGIN'] = 'https://localhost:' + env['HTTPS_PORT']
    with tempfile.TemporaryDirectory(prefix='notify-ntf5-') as directory:
        empty = Path(directory, 'empty.env')
        empty.touch()
        compose = ['docker', 'compose', '--project-directory', str(root), '--env-file', str(empty),
                   '-p', project, '-f', str(root / 'compose.yaml')]
        # Pin a reusable test-image name without altering the normal application image.
        override = Path(directory, 'image.json')
        override.write_text(json.dumps({'services': {'app': {'image': 'notify-ntf5-verification:local'}}}))
        compose += ['-f', str(override)]

        def run(command, cwd=root):
            subprocess.run(command, cwd=cwd, env=env, check=True)

        # Build the real frontend under synthetic backend/forbidden VITE values and
        # inspect all emitted bytes, including assets the browser does not request.
        run([npm, 'run', 'build'], root / 'frontend')
        assets = list((root / 'frontend/dist').rglob('*'))
        assert any(path.suffix == '.js' for path in assets)
        for path in assets:
            if path.is_file():
                content = path.read_bytes()
                assert marker.encode() not in content and forbidden.encode() not in content, \
                    f'Synthetic confidential value leaked into {path.relative_to(root)}'
        print('PASS: all frontend build artifacts exclude backend and forbidden VITE markers', flush=True)
        run(compose + ['config', '--quiet'])
        # Compose itself must reject both omitted and empty required passwords.
        for value in (None, ''):
            failure_env = env.copy()
            failure_env.pop('POSTGRES_PASSWORD', None)
            if value is not None:
                failure_env['POSTGRES_PASSWORD'] = value
            result = subprocess.run(compose + ['config', '--quiet'], cwd=root, env=failure_env,
                                    capture_output=True, text=True)
            assert result.returncode != 0 and 'POSTGRES_PASSWORD' in result.stderr
            assert marker not in result.stdout + result.stderr
        print('PASS: Compose rejects omitted/empty POSTGRES_PASSWORD without disclosing values', flush=True)
        try:
            if not args.skip_build:
                run(compose + ['build', 'app'])
            image = 'notify-ntf5-verification:local'
            metadata = subprocess.check_output(['docker', 'image', 'inspect', image], env=env)
            history = subprocess.check_output(['docker', 'history', '--no-trunc', image], env=env)
            assert marker.encode() not in metadata + history
            assert forbidden.encode() not in metadata + history
            print('PASS: image metadata/history exclude synthetic secret markers', flush=True)
            # Infrastructure E2E: the actual packaged image must exit unsuccessfully,
            # independently of Compose's variable interpolation and any running DB.
            for label, value in [('missing', None), ('empty', ''), ('whitespace', ' \t ')]:
                failure_env = env.copy()
                failure_env.pop('POSTGRES_PASSWORD', None)
                if value is not None:
                    failure_env['POSTGRES_PASSWORD'] = value
                result = subprocess.run(['docker', 'run', '--rm', '--env', 'POSTGRES_USER',
                                         '--env', 'POSTGRES_PASSWORD', image],
                                        env=failure_env, capture_output=True, text=True, timeout=60)
                assert result.returncode != 0
                assert 'Missing required environment variable: POSTGRES_PASSWORD.' in result.stdout + result.stderr
                assert marker not in result.stdout + result.stderr
                print(f'PASS: packaged image rejects {label} POSTGRES_PASSWORD; exit={result.returncode}; '
                      'Missing required environment variable: POSTGRES_PASSWORD. Set it before starting Notify.',
                      flush=True)
            run(compose + ['up', '-d', '--wait', '--wait-timeout', '180'])
            # The marker is the actual database password here, not an unused environment value.
            run([npm, 'run', 'test:e2e', '--', 'https.spec.ts', 'secrets.spec.ts'], root / 'frontend')
            logs = subprocess.check_output(compose + ['logs', '--no-color'], cwd=root, env=env)
            assert marker.encode() not in logs, 'Synthetic database password leaked into stack logs'
            print('PASS: isolated HTTPS/database stack, desktop/mobile tests and log non-disclosure', flush=True)
        finally:
            # Only this random, explicitly named project owns this temporary database.
            run(compose + ['down', '--volumes', '--remove-orphans'])


if __name__ == '__main__':
    main()
