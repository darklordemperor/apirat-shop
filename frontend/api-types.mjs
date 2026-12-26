/**
 * Writes src/app/core/api/api.schema.ts from the descriptions of the services: `npm run api-types`. With `--check` it
 * only says whether that file is up to date, and whether a service answers every address that the website calls. The descriptions in ../openapi come from ApiDescriptionTest of each
 * service, and api.check.ts compares the types of the website with them.
 */
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { format, resolveConfig } from 'prettier';

const FOLDER = '../openapi';
const FILE = 'src/app/core/api/api.schema.ts';
/** Answered by the gateway itself. */
const OF_THE_GATEWAY = /^\/api\/v1\/(auth\/|browser-reports$)/;

/** `com.apirat.shop.order.presentation.OrderController.CancelRequest` becomes `OrderController.CancelRequest`. */
const shortName = (name) => name.replaceAll(/[Cc]om\.apirat\.(?:[a-z]+\.)+/g, ' ').trim();

const quoted = (text) => `'${text}'`;

/** Every `/api/v1/…` text in the website that no service has; `${id}` stands for any part of an address. */
function unknownAddresses(paths) {
  const known = paths.map((path) => path.split('/'));
  const isKnown = (address) =>
    known.some(
      (parts) =>
        parts.length === address.length &&
        parts.every((part, i) => part === address[i] || address[i] === '*' || part[0] === '{'),
    );
  return readdirSync('src/app', { recursive: true })
    .filter((file) => file.endsWith('.ts') && !file.endsWith('.spec.ts'))
    .flatMap((file) =>
      [...readFileSync(`src/app/${file}`, 'utf8').matchAll(/(['`])(\/api\/v1\/.*?)\1/g)]
        .map(([, , address]) => address)
        .filter((address) => !OF_THE_GATEWAY.test(address))
        .filter((address) => {
          const parts = address.replaceAll(/\$\{[^}]*\}/g, '*').split('?')[0];
          return !isKnown(parts.split('/'));
        })
        .map((address) => `${file}: ${address}`),
    );
}

function typeOf(schema, service) {
  if (schema.$ref) {
    const name = shortName(schema.$ref.split('/').pop());
    return `${service}[${quoted(name)}]`;
  }
  if (schema.enum) {
    return schema.enum.map(quoted).join(' | ');
  }
  // Such as "th|en"
  if (/^\w+(\|\w+)+$/.test(schema.pattern ?? '')) {
    return schema.pattern.split('|').map(quoted).join(' | ');
  }
  switch (schema.type) {
    case 'array':
      return `readonly (${typeOf(schema.items, service)})[]`;
    case 'integer':
    case 'number':
      return 'number';
    case 'boolean':
    case 'string':
      return schema.type;
    case 'object':
      return schema.additionalProperties
        ? `Readonly<Record<string, ${typeOf(schema.additionalProperties, service)}>>`
        : objectOf(schema, service);
    default:
      return 'unknown';
  }
}

function objectOf(schema, service) {
  const required = new Set(schema.required);
  const properties = Object.entries(schema.properties ?? {}).map(
    ([name, property]) =>
      `readonly ${name}${required.has(name) ? '' : '?'}: ${typeOf(property, service)};`,
  );
  return `{ ${properties.join(' ')} }`;
}

const paths = [];
const parts = ['// Written by api-types.mjs. Do not change it by hand.\n'];
for (const file of readdirSync(FOLDER).sort()) {
  const service = file
    .replace('.json', '')
    .replaceAll(/(?:^|-)([a-z])/g, (_, letter) => letter.toUpperCase());
  const description = JSON.parse(readFileSync(`${FOLDER}/${file}`, 'utf8'));
  paths.push(...Object.keys(description.paths));
  const { schemas } = description.components;
  const names = Object.keys(schemas).map(shortName);
  if (new Set(names).size < names.length) {
    throw new Error(`Two types of ${file} have the same name`);
  }
  parts.push(
    `export interface ${service} {`,
    ...Object.entries(schemas).map(
      ([name, schema]) => `  readonly ${quoted(shortName(name))}: ${typeOf(schema, service)};`,
    ),
    '}\n',
  );
}

const text = await format(parts.join('\n'), {
  ...(await resolveConfig(FILE)),
  endOfLine: 'lf',
  filepath: FILE,
});
if (process.argv.includes('--check')) {
  const problems = unknownAddresses(paths).map((address) => `No service answers ${address}`);
  if (readFileSync(FILE, 'utf8').replaceAll('\r\n', '\n') !== text) {
    problems.push('api.schema.ts is not up to date: run npm run api-types');
  }
  if (problems.length > 0) {
    console.error(problems.join('\n'));
    process.exit(1);
  }
} else {
  writeFileSync(FILE, text);
}
