# Apirat Shop storefront

[Shop setup](../README.md) · [Buyer walkthrough](../docs/concepts.md) · [Rendering](../docs/concepts/rendering.md) · [API checks](../docs/concepts/api-contracts.md)

From this directory use Node 24 and `npm.cmd ci` on a fresh checkout. The development server shows Thai. The production build includes English at `/en/`. Use the root setup for the gateway and services.

This project was generated using [Angular CLI](https://github.com/angular/angular-cli) version 22.3.2.

## Development server

To start a local development server, run:

```bash
npm.cmd start
```

Once the server is running, open your browser and navigate to `http://localhost:4200/`. The application will automatically reload whenever you modify any of the source files.

## Code scaffolding

Angular CLI includes powerful code scaffolding tools. To generate a new component, run:

```bash
ng generate component component-name
```

For a complete list of available schematics (such as `components`, `directives`, or `pipes`), run:

```bash
ng generate --help
```

## Building

To build the project run:

```bash
npm.cmd run build
```

This will compile your project and store the build artifacts in the `dist/` directory. By default, the production build optimizes your application for performance and speed.

## Running unit tests

To execute unit tests with the [Vitest](https://vitest.dev/) test runner, use the following command:

```bash
npm.cmd test -- --watch=false
```

## Running end-to-end tests

For end-to-end (e2e) testing, run:

```bash
npm.cmd run e2e
```

The [Playwright configuration](playwright.config.ts) uses Chromium, mobile WebKit and Firefox. Point `E2E_BASE_URL` at an isolated seeded stack with Mailpit. Otherwise Playwright can start the dev server but the services and test data are still required. Use `npm.cmd run e2e -- --list` to inspect cases without modifying demo data.

## Additional Resources

For more information on using the Angular CLI, including detailed command references, visit the [Angular CLI Overview and Command Reference](https://angular.dev/tools/cli) page.
