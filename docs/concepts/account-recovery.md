# What does resetting the second step remove?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

A customer loses a phone. Keycloak owns the authenticator app and passwordless passkeys. A passkey offers an alternative login while the password remains available.

```mermaid
flowchart TD
    A["Admin checks target"] --> B["List matching credentials"]
    B --> C["Remove each in Keycloak"]
```

## How it works

[ModerateUserUseCase.java · L55–62](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/ModerateUserUseCase.java#L55-L62)

```java
        users.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
if (identityProvider.isAdmin(user.keycloakSub())) {
    throw new BusinessConflictException(
            "admin-login-protected", "The authenticator of an admin cannot be removed here");
}
actions.append(
        admin, "AUTHENTICATOR_REMOVED", new Target(userId, user.username()), null, Instant.now(clock));
identityProvider.removeAuthenticators(user.keycloakSub());
```

The moderation path protects admins and records the action. The adapter enumerates matching authenticators and requests deletion for each one, including passkeys.

[KeycloakIdentityProvider.java · L149–163](../../services/user-service/src/main/java/com/apirat/shop/user/infrastructure/identity/KeycloakIdentityProvider.java#L149-L163)

```java
public void removeAuthenticators(String keycloakSub) {
    findAuthenticators(keycloakSub)
            .forEach(authenticator -> call(
                    "remove an authenticator",
                    () -> restClient
                            .delete()
                            .uri(
                                    "/admin/realms/{realm}/users/{id}/credentials/{credential}",
                                    properties.realm(),
                                    keycloakSub,
                                    authenticator.id())
                            .header(HttpHeaders.AUTHORIZATION, bearer())
                            .retrieve()
                            .toBodilessEntity()));
}
```

### Admins cannot do without it

`AdminLoginFilter` in the gateway stands in front of `/api/v1/admin/**`. It asks user-service whether the admin has an authenticator app; a passkey alone is not enough. Everything that changes something also needs a login of the last 30 minutes, so a computer that was left open cannot approve or block. The website then offers to log in again and returns to the same page.

## Failure and limits

Removing a single lost device through this reset can affect other devices. Remote deletes do not roll back with a local database transaction.

## How to check

Read findAuthenticators immediately above removeAuthenticators. Expect both credential types. Inspect the admin guard without deleting a credential.

Related · [Why does saving a photo first make a GET request?](csrf.md)

---

Previous · [What if Keycloak goes offline during shopping?](login-keys.md) · Next · [When does an approved seller get a shop?](seller-approval.md)
