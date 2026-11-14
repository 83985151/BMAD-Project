// 仅测试层丢弃已提交的响应；不安装生产故障入口。
const fs = require('node:fs');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
async function main() {
  let input = ''; for await (const chunk of process.stdin) input += chunk;
  const config = JSON.parse(input); input = '';
  const { chromium } = require(config.playwrightModule);
  const { createServer } = await import(pathToFileURL(path.join(config.repoRoot, 'frontend/node_modules/vite/dist/node/index.js')).href);
  const checks = [];
  const assert = (name, ok) => { checks.push({ name, passed: !!ok }); if (!ok) throw new Error(name); };
  let vite, context, page, posts = 0, committed, independent, stage = '启动Vite', detailGets = 0;
  const timer = setTimeout(() => process.exit(1), 70000); // 父执行器在finally回收本轮浏览器树。
  const write = value => fs.writeFileSync(path.join(config.proof, 'browser-result.json'), JSON.stringify(value, null, 2), 'utf8');
  try {
    assert('输入样本中文及补充平面字符无损', config.reason.trim() === '网络响应丢失，场地不可用😀');
    vite = await createServer({ root: path.join(config.repoRoot, 'frontend'), configFile: path.join(config.repoRoot, 'frontend/vite.config.js'),
      logLevel: 'error', server: { host: '127.0.0.1', port: 0, strictPort: true, proxy: { '/api': config.base } } });
    await vite.listen();
    const origin = `http://127.0.0.1:${vite.httpServer.address().port}`;
    stage = '启动Edge';
    context = await chromium.launchPersistentContext(path.join(config.proof, 'browser-profile'), { executablePath: config.edge, headless: true, viewport: { width: 1280, height: 960 } });
    page = await context.newPage(); page.setDefaultTimeout(15000);
    const errors = []; page.on('pageerror', () => errors.push('浏览器未处理脚本错误'));
    const endpoint = `/api/admin/event-cancellations/${config.eventId}`;
    page.on('request', request => { if (new URL(request.url()).pathname === endpoint && request.method() === 'GET') detailGets++; });
    await page.route(`**${endpoint}/cancel`, async route => {
      posts++;
      const response = await route.fetch({ maxRetries: 0 });
      assert('代理收到真实取消200', response.status() === 200);
      committed = await response.json();
      const verification = await context.request.get(origin + endpoint);
      assert('丢弃响应前独立GET成功', verification.status() === 200);
      independent = await verification.json();
      assert('丢弃前确认事务已提交', independent.event.lifecycle === 'CANCELLED' && independent.cancellation.cancellationId === committed.cancellation.cancellationId);
      assert('独立读取保持真实管理员及原原因', independent.cancellation.actorUserId === config.actorId && independent.cancellation.publicReason === config.reason.trim());
      await route.abort('failed');
    });
    stage = '打开登录页'; await page.goto(origin, { waitUntil: 'domcontentloaded' });
    stage = '填写用户名';
    await page.getByLabel('用户名', { exact: true }).fill('dev_admin');
    stage = '填写密码';
    await page.getByLabel('密码', { exact: true }).fill(config.password);
    stage = '真实登录'; await page.getByRole('button', { name: '登录', exact: true }).click(); config.password = '';
    const section = page.getByRole('region', { name: '活动取消', exact: true });
    stage = '选择取消活动'; await section.getByRole('button', { name: new RegExp(`^${config.eventId} ·`) }).click();
    await section.getByLabel('公开原因', { exact: true }).fill(config.reason);
    await section.getByRole('button', { name: '下架并取消活动', exact: true }).click();
    stage = '提交并丢弃响应'; await section.getByRole('button', { name: '确认取消活动', exact: true }).click();
    await section.getByRole('status').filter({ hasText: '取消结果未知' }).waitFor();
    assert('响应丢失后只发送一次取消', posts === 1);
    assert('未知结果禁止直接再提交', await section.getByRole('button', { name: '下架并取消活动', exact: true }).isDisabled());
    assert('当前输入保留', await section.getByLabel('公开原因', { exact: true }).inputValue() === config.reason);
    assert('恢复标记保留', await page.evaluate(key => sessionStorage.getItem(key), `event-cancellation:${config.actorId}`) === config.eventId);
    await page.screenshot({ path: path.join(config.proof, 'U01-unknown.png'), fullPage: true });
    stage = '刷新并显式核实'; const beforeReloadGets = detailGets;
    await page.reload({ waitUntil: 'domcontentloaded' });
    await section.getByRole('status').filter({ hasText: '上次取消结果未知' }).waitFor();
    assert('刷新不自动读取详情', detailGets === beforeReloadGets);
    assert('刷新后仍保留恢复标记', await page.evaluate(key => sessionStorage.getItem(key), `event-cancellation:${config.actorId}`) === config.eventId);
    const verificationResponse = page.waitForResponse(response => new URL(response.url()).pathname === endpoint && response.request().method() === 'GET');
    await section.getByRole('button', { name: '核实最新活动与取消结果', exact: true }).click();
    assert('显式点击触发真实详情GET', (await verificationResponse).status() === 200 && detailGets === beforeReloadGets + 1);
    await section.getByText('原取消原因：', { exact: false }).waitFor();
    assert('刷新及核实没有自动重放', posts === 1);
    assert('页面读取已取消的权威结果', (await section.innerText()).includes('状态 已取消') && (await section.innerText()).includes(config.reason.trim()));
    assert('已取消后不提供再次提交入口', await section.getByRole('button', { name: '下架并取消活动', exact: true }).count() === 0);
    assert('只读取未确认时不清理标记', await page.evaluate(key => sessionStorage.getItem(key), `event-cancellation:${config.actorId}`) === config.eventId);
    await section.getByRole('button', { name: '已核对当前活动与取消结果', exact: true }).click();
    assert('人工确认后清除恢复标记', await page.evaluate(key => sessionStorage.getItem(key), `event-cancellation:${config.actorId}`) === null);
    assert('浏览器无未处理脚本错误', errors.length === 0);
    await page.screenshot({ path: path.join(config.proof, 'U01-verified.png'), fullPage: true });
    // 不导出Cookie、CSRF、snapshot或cancellationToken。
    const safe = value => ({ event: { eventId: value.event.eventId, lifecycle: value.event.lifecycle, publicCancellationReason: value.event.publicCancellationReason },
      cancellation: { cancellationId: value.cancellation.cancellationId, actorUserId: value.cancellation.actorUserId, cancelledAt: value.cancellation.cancelledAt, publicReason: value.cancellation.publicReason } });
    write({ case: 'U01', execution: 'PASS', review: 'PENDING_C', scenario: '已提交后响应丢失，刷新并显式核实', checks, posts, committed: safe(committed), authoritativeResult: safe(independent), wholeStoryStatus: 'in-progress' });
    console.log('U01浏览器断言通过；数据库断言及进程清理尚待执行');
  } catch (error) {
    await page?.screenshot({ path: path.join(config.proof, 'failure-local-only.png'), fullPage: true }).catch(() => {});
    write({ case: 'U01', execution: 'FAIL', stage, checks, posts, error: '浏览器定向验收失败，详见断言及仅本地诊断截图；不输出认证或响应敏感信息' });
    throw new Error('U01浏览器验收未通过');
  } finally {
    await context?.close(); await vite?.close(); clearTimeout(timer);
  }
}
main().catch(error => { console.error(error.message); process.exitCode = 1; });
