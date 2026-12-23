// Read the route declaration without executing the application or its imports.
const fs = require("node:fs");
const path = require("node:path");
const crypto = require("node:crypto");
const ts = require("typescript");

const root = path.resolve(__dirname, "..");
const routerFile = path.join(root, "src/router/index.js");
const matrixFile = path.join(root, "src/permissions/matrix.js");
const output = path.resolve(
  root,
  "../docs/design/full-site-redesign/route-inventory.json",
);
const parse = (file) =>
  ts.createSourceFile(
    file,
    fs.readFileSync(file, "utf8"),
    ts.ScriptTarget.Latest,
    true,
    ts.ScriptKind.JS,
  );
const source = parse(routerFile);
const matrix = parse(matrixFile);
const declaration = (tree, name) => {
  let value;
  const visit = (node) => {
    if (ts.isVariableDeclaration(node) && node.name.getText(tree) === name)
      value = node.initializer;
    ts.forEachChild(node, visit);
  };
  visit(tree);
  if (!value) throw new Error(`Missing declaration: ${name}`);
  return value;
};
let presets;
const read = (node) => {
  if (ts.isStringLiteral(node)) return node.text;
  if (node.kind === ts.SyntaxKind.TrueKeyword) return true;
  if (node.kind === ts.SyntaxKind.FalseKeyword) return false;
  if (ts.isArrayLiteralExpression(node)) return node.elements.map(read);
  if (ts.isObjectLiteralExpression(node)) {
    const result = {};
    for (const property of node.properties) {
      if (ts.isSpreadAssignment(property))
        Object.assign(result, read(property.expression));
      else if (ts.isPropertyAssignment(property))
        result[property.name.text] = read(property.initializer);
      else
        throw new Error(`Unsupported static property: ${property.getText()}`);
    }
    return result;
  }
  if (
    ts.isCallExpression(node) &&
    ts.isIdentifier(node.expression) &&
    node.expression.text === "accessMeta"
  ) {
    return Object.assign(
      {},
      ...node.arguments.map((arg) => {
        const name = read(arg);
        if (!presets[name]) throw new Error(`Unknown access preset: ${name}`);
        return presets[name];
      }),
    );
  }
  // Routes currently use lazy imports. Do not run them to discover components.
  if (ts.isArrowFunction(node)) {
    const imports = [];
    const visit = (child) => {
      if (
        ts.isCallExpression(child) &&
        child.expression.kind === ts.SyntaxKind.ImportKeyword
      )
        imports.push(read(child.arguments[0]));
      ts.forEachChild(child, visit);
    };
    visit(node);
    if (imports.length === 1) return imports[0];
  }
  throw new Error(`Unsupported static expression: ${node.getText()}`);
};
presets = read(declaration(matrix, "ACCESS_PRESETS"));
const guards = read(declaration(matrix, "ROLE_GUARDS"));
const records = [];
const walk = (routes, parentPath = "", inheritedMeta = {}) => {
  for (const route of routes) {
    const url = route.path.startsWith("/")
      ? route.path
      : `${parentPath}/${route.path}`;
    const meta = { ...inheritedMeta, ...route.meta };
    const roles = Object.entries(guards)
      .filter(([guard]) => meta[guard])
      .flatMap(([, values]) => values);
    const componentFile = path.resolve(
      path.dirname(routerFile),
      route.component,
    );
    if (!fs.existsSync(componentFile))
      throw new Error(`Missing component: ${route.component}`);
    if (records.some((record) => record.path === url))
      throw new Error(`Duplicate route: ${url}`);
    records.push({
      pageId: `UI-${String(records.length + 1).padStart(3, "0")}`,
      path: url,
      kind: route.children ? "layout-redirect" : "page",
      component: path
        .relative(path.join(root, "src"), componentFile)
        .replaceAll("\\", "/"),
      meta,
      roles: [...new Set(roles)],
      ...(route.redirect ? { redirect: route.redirect } : {}),
      ...(route.props ? { props: route.props } : {}),
      dynamic: url.includes(":"),
    });
    if (route.children) walk(route.children, url, meta);
  }
};
walk(read(declaration(source, "routes")));
const hash = (file) =>
  crypto
    .createHash("sha256")
    .update(fs.readFileSync(file, "utf8").replaceAll("\r\n", "\n"))
    .digest("hex");
const result =
  JSON.stringify(
    {
      schemaVersion: 1,
      sourceHashFormat: "SHA-256 of UTF-8 source text normalized to LF",
      scope:
        "Source inventory only; not browser, API authorization, or design acceptance",
      sources: {
        "src/router/index.js": hash(routerFile),
        "src/permissions/matrix.js": hash(matrixFile),
      },
      counts: {
        records: records.length,
        pages: records.filter((r) => r.kind === "page").length,
        layouts: records.filter((r) => r.kind !== "page").length,
      },
      routes: records,
    },
    null,
    2,
  ) + "\n";
if (process.argv.includes("--check")) {
  if (
    !fs.existsSync(output) ||
    fs.readFileSync(output, "utf8").replaceAll("\r\n", "\n") !== result
  )
    throw new Error(
      "Route inventory is stale; run node scripts/ui-route-inventory.cjs",
    );
} else {
  fs.mkdirSync(path.dirname(output), { recursive: true });
  fs.writeFileSync(output, result);
}
console.log(
  `Route inventory ${process.argv.includes("--check") ? "verified" : "written"}: ${records.length} records`,
);
