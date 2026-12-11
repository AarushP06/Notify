[← Back to README](../README.md)

# HTTPS and TLS

## Deployment TLS requirements and scope

Caddy was chosen over Nginx (more explicit TLS plumbing) and native Spring TLS
(additional HTTP connector/keystore handling) because one small config can handle
TLS, redirection and a shared React/API origin. Mounted PEMs support an existing
platform/CA without assuming a public domain or introducing ACME infrastructure.
See [Caddy TLS](https://caddyserver.com/docs/caddyfile/directives/tls),
[proxy headers](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy)
and [Spring Boot 4.2 properties](https://docs.spring.io/spring-boot/appendix/application-properties/index.html).

For a deployment, obtain a recognized CA certificate for the actual hostname
using the deployment platform or an approved CA process. Set `PUBLIC_HOST` to
that hostname, `APP_BIND_ADDRESS=0.0.0.0`, `APP_PORT=80`, `HTTPS_PORT=443`, and
`TLS_CERT_FILE`/`TLS_KEY_FILE` to protected host files (full certificate chain plus
private key). Keep keys outside Git and the image, restrict host permissions and
renew them through the certificate owner. Recreate `proxy` after replacing mounted
certificate files: `docker compose up -d --force-recreate proxy`. This implementation
does not automatically renew mounted certificates. Permit only public TCP 80/443;
keep app and database unpublished. TLS is restricted to 1.2 and 1.3.

After validating deployment and renewal, the owner may opt into `HSTS_MAX_AGE=3600`
and gradually increase it; it affects all ports of the hostname. Do not enable
preload or includeSubDomains without a separate domain-wide review. Production
database accounts/secrets (NTF-6 dependencies), Auth0 origin changes (NTF-4/NTF-21)
and deployed certificate provisioning (NTF-28/deployment owner) remain coordinated
work. Publishing an image to GHCR is not a deployed HTTPS environment; no
production TLS verification is claimed.

From the repository root:

```sh
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 180
```

The Docker image build skips backend tests because it does not mount the host
Docker daemon. Run Maven tests separately as above.
