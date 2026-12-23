// Deterministic source inventory; it does not execute router guards or business code.
const fs = require('node:fs');
const path = require('node:path');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const { baseParse } = require('@vue/compiler-dom');

const frontend = path.resolve(__dirname, '..');
const root = path.resolve(frontend, '..');
const sourceRoot = path.join(frontend, 'src');
const relative = (file) => path.relative(sourceRoot, file).replaceAll('\\', '/');
const walk = (dir) => fs.readdirSync(dir, { withFileTypes: true })
  .sort((a, b) => a.name.localeCompare(b.name, 'en'))
  .flatMap((entry) => entry.isDirectory() ? walk(path.join(dir, entry.name)) : [path.join(dir, entry.name)]);
const consumers = [];
for (const file of walk(sourceRoot).filter((file) => /\.(vue|[jt]s)$/.test(file) && !/\.(test|spec)\.[jt]s$/.test(file))) {
  const text = fs.readFileSync(file, 'utf8');
  const row = { file: relative(file), el: 0, ant: 0, elImports: 0, antImports: 0 };
  let scripts = [text];
  if (file.endsWith('.vue')) {
    // A legacy SFC has a leading JSDoc usage example containing <template>.
    // Ignore that documentation block for inventory only; never rewrite source.
    const { descriptor, errors } = parse(text.replace(/^\s*\/\*\*[\s\S]*?\*\/\s*/, ''), { filename: file });
    if (errors.length) throw new Error(`SFC parse failed: ${row.file}`);
    scripts = [descriptor.script?.content, descriptor.scriptSetup?.content].filter(Boolean);
    if (descriptor.template) {
      const visit = (node) => {
        if (node.type === 1) {
          if (/^(el-|El[A-Z])/.test(node.tag)) row.el++;
          if (/^(a-|A[A-Z])/.test(node.tag)) row.ant++;
        }
        node.children?.forEach(visit);
      };
      visit(baseParse(descriptor.template.content));
    }
  }
  for (const script of scripts) {
    const ast = ts.createSourceFile(file, script, ts.ScriptTarget.Latest, true);
    for (const node of ast.statements) {
      if (!ts.isImportDeclaration(node) || !ts.isStringLiteral(node.moduleSpecifier)) continue;
      const moduleName = node.moduleSpecifier.text;
      if (/^element-plus(?:\/|$)/.test(moduleName)) row.elImports++;
      if (/^(ant-design-vue|@ant-design\/icons-vue)(?:\/|$)/.test(moduleName)) row.antImports++;
    }
  }
  if (row.el || row.ant || row.elImports || row.antImports) consumers.push(row);
}

const routerPath = path.join(sourceRoot, 'router/index.js');
const routerText = fs.readFileSync(routerPath, 'utf8');
const routerAst = ts.createSourceFile(routerPath, routerText, ts.ScriptTarget.Latest, true);
const declaration = routerAst.statements.filter(ts.isVariableStatement)
  .flatMap((node) => [...node.declarationList.declarations])
  .find((node) => node.name.getText(routerAst) === 'routes');
if (!declaration || !ts.isArrayLiteralExpression(declaration.initializer)) throw new Error('routes array not found');
const routes = [];
const readRoutes = (array, parent = '') => {
  for (const route of array.elements) {
    if (!ts.isObjectLiteralExpression(route)) throw new Error('Unsupported route expression');
    const props = new Map(route.properties.filter(ts.isPropertyAssignment).map((node) => [node.name.getText(routerAst), node.initializer]));
    const routePath = props.get('path');
    if (!routePath || !ts.isStringLiteral(routePath)) throw new Error('Nonliteral route path');
    const fullPath = routePath.text.startsWith('/') ? routePath.text : `${parent}/${routePath.text}`.replace(/\/+/g, '/');
    const component = props.get('component')?.getText(routerAst).match(/import\(["']([^"']+)["']\)/)?.[1];
    const file = component ? relative(path.resolve(path.dirname(routerPath), component)) : '';
    const redirect = props.get('redirect');
    if (redirect && !ts.isStringLiteral(redirect)) throw new Error('Nonliteral redirect');
    routes.push({ path: fullPath, file, redirect: redirect?.text || '' });
    const children = props.get('children');
    if (children) {
      if (!ts.isArrayLiteralExpression(children)) throw new Error('Nonliteral children');
      readRoutes(children, fullPath);
    }
  }
};
readRoutes(declaration.initializer);
const total = (key) => consumers.reduce((sum, row) => sum + row[key], 0);
const kind = (row) => {
  if (!row) return '无直接库引用，待页面验收';
  const el = row.el + row.elImports > 0;
  const ant = row.ant + row.antImports > 0;
  return el && ant ? '混合，待迁移验收' : el ? 'Element Plus，待迁移' : 'AntDV直接引用，待页面验收';
};
const lines = [
  '# 组件迁移追踪（源码盘点）', '',
  '由 `node learning-frontend/scripts/component-migration-inventory.cjs` 生成；请在迁移后重跑。生成器不覆盖其他文件。', '',
  'P1基础接线已整合；P2已按用户确认启用学术蓝/MiSans及html `data-design-system="v2"`，由 `data-theme` 选择明暗。当前保留Element Plus正文与公共消费者。页面验收状态见 [统一执行台账](plans/ui-redesign/execution-ledger.md)，此生成器仅统计源码，不自动认定迁移完成。', '',
  '口径：扫描src生产Vue/JS/TS文件，排除test/spec；忽略SFC开头JSDoc用例后，以Vue模板AST统计标签出现次数（el-/El与a-/A），脚本AST统计直接库import声明数（包含图标与locale），不是运行实例数。未追踪动态component、全局别名、间接封装和组件调用图；无直接引用不等于完成迁移。路由按当前静态routes数组展开，包含布局重定向和404。', '',
  `- 直接消费者文件：${consumers.length}`,
  `- Element Plus模板标签：${total('el')}；直接import声明：${total('elImports')}`,
  `- AntDV模板标签：${total('ant')}；直接import声明（含图标/locale）：${total('antImports')}`,
  `- 路由记录：${routes.length}；本清单不推断已验收页数（以统一执行台账的交互、主题、响应式、权限与接口证据为准）`, '',
  '## 当前路由与迁移状态', '',
  '| 路由 | 页面/布局（src/） | 重定向 | 直接源码状态 |',
  '| --- | --- | --- | --- |',
  ...routes.map((route) => `| ${route.path} | ${route.file} | ${route.redirect || '—'} | ${kind(consumers.find((row) => row.file === route.file))} |`), '',
  '## 所有直接消费者', '',
  '| src/文件 | EP标签 | AntDV标签 | EP imports | AntDV imports | 迁移状态 |',
  '| --- | ---: | ---: | ---: | ---: | --- |',
  ...consumers.map((row) => `| ${row.file} | ${row.el} | ${row.ant} | ${row.elImports} | ${row.antImports} | ${kind(row)} |`), '',
  '## 后续验收门槛', '',
  '- 每个页面需记录真实接口的加载、空、错误、权限与成功状态，确认新组件行为符合原合同。',
  '- 明暗主题、键盘焦点、触摸目标、减少动画及强制颜色需在浏览器核验；文件存在或引用数清零均不自动标记完成。',
  '- Element Plus移除前须重跑盘点并检查动态与间接消费者，不以本静态清单单独作删除依据。', '',
];
const output = path.join(root, 'docs/component-migration-tracking.md');
const markdown = lines.join('\n');
if (process.argv.includes('--check')) {
  if (!fs.existsSync(output) || fs.readFileSync(output, 'utf8') !== markdown) {
    console.error('Migration inventory is stale. Run the generator.');
    process.exitCode = 1;
  }
} else {
  fs.writeFileSync(output, markdown, 'utf8');
}
console.log(`Inventory: ${consumers.length} consumers; ${routes.length} routes; EP ${total('el')} / AntDV ${total('ant')} template tags.`);
