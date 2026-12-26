# How do shop and login traffic reach different servers?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

The production overlay uses two public hostnames. Caddy routes shop traffic to Express and the login host to Keycloak.

```mermaid
flowchart TD
    A["Public hostname"] --> B["Caddy host selection"]
    B --> C["Storefront or restricted login"]
```

## How it works

[Caddyfile · L11–18](../../docker/caddy/Caddyfile#L11-L18)

```text
{$SHOP_HOST} {
	import security
	encode zstd gzip
	reverse_proxy frontend:4200 {
		# During an update one of two web servers ends
		lb_try_duration 5s
	}
}
```

The shop enables compression and forwards to port 4200. The login route rejects administrative and management paths before forwarding to the identity server. Both import the security headers.

[Caddyfile · L20–26](../../docker/caddy/Caddyfile#L20-L26)

```text
{$LOGIN_HOST} {
	import security
	# Administration goes through a tunnel, see DEPLOY.md
	@internal path /admin* /realms/master* /metrics* /health*
	respond @internal 404
	reverse_proxy keycloak:8080
}
```

## Failure and limits

Incorrect public origins can break login redirects and shared links. The HTTP development balancer has a different role. Monitoring is optional and separate.

## How to check

Compare the SHOP_HOST and LOGIN_HOST bindings in compose.production.yaml with DEPLOY.md. Review the route order without connecting to a server.

Related · [What does the published latency number measure?](load-tests.md)

---

Previous · [What runs inside a deployed web or service container?](containers.md) · Next · [What happens if a replacement never becomes healthy?](rolling-updates.md)
