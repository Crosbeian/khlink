"""Conversations open from the phone's saved page and refresh behind it."""

from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]
ASSETS = [ROOT / "android/app/src/main/assets/workbench", ROOT / "kh-link-desktop/src"]
ORIGIN = "https://workbench.khlink.invalid/"


def serve(route):
    for directory in ASSETS:
        path = directory / route.request.url.removeprefix(ORIGIN)
        if path.is_file():
            route.fulfill(path=path)
            return
    route.abort()


# The computer answers a conversation only when the test releases it.
BRIDGE = """
const threads = Array.from({length: 30}, (_, i) => ({id:'t' + i, backend:'claude', title:'对话 ' + String(i).padStart(2, '0'),
  status:'idle', updatedAt: 1796000000000 - i * 60000}));
const groups = [{id:'g1', name:'一起看看', members:[{threadId:'t0', backend:'claude'}], updatedAt: 1}];
const page = (id, text) => ({items:[{id:id + '-u', order:1, createdAt:1, type:'userMessage', text:'问题 ' + id},
  {id:id + '-a', order:2, createdAt:2, type:'agentMessage', text}], hasMore:false});
const saved = new Map(), held = [], log = [];
window.qa = {groups, log, held, saved, page,
  release(match, value) { for (const h of held.splice(0)) h.route.includes(match) ? h.answer(value) : held.push(h); }};
window.KhAndroid = {
  workbenchScope: () => localStorage.getItem('qa-late') ? '' : 'qa',
  peekRead: route => { const v = saved.get(route.replace('&sync=1', '')); return v ? JSON.stringify({value: v}) : null; },
  send(id, method, route) {
    if (route.includes('/events?')) return;
    const answer = value => acceptWorkbench(id, true, JSON.stringify({value}));
    if (route === '/workbench/bootstrap' && localStorage.getItem('qa-late')) return;
    if (route === '/workbench/bootstrap') return queueMicrotask(() => answer({groups, threads, prefs:{}, seq:1}));
    if (route.includes('/items?') || route.includes('/timeline?')) { log.push(route); held.push({route, answer}); return; }
    queueMicrotask(() => answer({}));
  }};
"""


with sync_playwright() as playwright:
    browser = playwright.chromium.launch(channel="msedge")
    page = browser.new_page(viewport={"width": 370, "height": 800}, is_mobile=True, has_touch=True)
    page.route(ORIGIN + "**", serve)
    page.add_init_script(BRIDGE)
    page.goto(ORIGIN + "mobile.html")
    page.evaluate("applyWorkbenchTheme({id:'minimal', tokens:{}})")
    row = lambda i: page.locator(f'[data-action=select-thread][data-id=t{i}]')

    # Rows in view are read ahead, one at a time.
    row(0).wait_for()
    page.wait_for_timeout(1200)
    assert page.evaluate("qa.log.length") == 1
    for n in range(2, 12):
        page.evaluate("qa.release('', {items:[], entries:[], members:[]})")
        page.wait_for_timeout(180)
    page.wait_for_timeout(700)
    warmed = page.evaluate("qa.log")
    assert 5 <= len(set(warmed)) <= 10, warmed
    assert len(set(warmed)) == len(warmed), "each row is read once"
    assert not any("sync=1" in r for r in warmed)

    # A saved page is on screen in the same frame as the tap, without its old live controls.
    page.evaluate("""() => {
      const old = qa.page('t1', '手机里存着的回答');
      old.items.push({id:'q', order:3, type:'codexQuestion', text:'要不要继续？'});
      old.question = {prompt:{questions:[{id:'q', question:'要不要继续？'}]}};
      old.stream = {text:'旧的半句'};
      qa.saved.set('/workbench/threads/t1/items?limit=120', old);
    }""")
    row(1).evaluate("e => { e.click(); window.first = document.getElementById('wb-stream').innerText; }")
    first = page.evaluate("first")
    assert page.locator("body.is-checking").count() == 1
    assert "手机里存着的回答" in first and "正在读取" not in first, first
    assert "旧的半句" not in first and "没有回答" not in first, first
    assert page.locator(".wb-interact-card").count() == 0
    page.evaluate("qa.release('/t1/', qa.page('t1', '电脑上的新回答'))")
    page.get_by_text("电脑上的新回答").wait_for()
    page.wait_for_timeout(50)
    assert page.locator("body.is-checking").count() == 0
    assert page.get_by_text("手机里存着的回答").count() == 0

    # Nothing saved: the old notice, then the computer's page.
    page.evaluate("mobileBack()")
    row(2).click()
    page.get_by_text("正在读取对话…").wait_for()
    page.evaluate("qa.release('/t2/', qa.page('t2', '第二条回答'))")
    page.get_by_text("第二条回答").wait_for()
    # A long page opens on its last rows, then fills in above without moving them.
    page.evaluate("mobileBack()")
    page.evaluate("""() => { const long = {hasMore:true, items:Array.from({length:120}, (_, i) => (
        {id:'l' + i, order:i + 5, createdAt:i, type:i % 2 ? 'agentMessage' : 'userMessage', text:'第 ' + i + ' 条'}))};
      qa.saved.set('/workbench/threads/t4/items?limit=120', long); }""")
    row(4).evaluate("""e => { e.click(); const s = document.getElementById('wb-stream');
      window.opening = {rows:s.children.length, last:s.innerText.includes('第 119 条'), more:!!s.querySelector('[data-action=load-more]'),
        fills:s.scrollHeight > s.clientHeight, end:s.scrollHeight - s.clientHeight - s.scrollTop < 2}; }""")
    assert page.evaluate("opening") == {"rows": 18, "last": True, "more": False, "fills": True, "end": True}
    page.locator("[data-action=load-more]").wait_for(state="attached")
    assert page.locator("#wb-stream > *").count() == 121
    assert page.evaluate("(() => { const s = document.getElementById('wb-stream'); return s.scrollHeight - s.clientHeight - s.scrollTop < 2; })()")
    page.locator("body.is-syncing").wait_for()
    page.evaluate("qa.release('/t4/', qa.saved.get('/workbench/threads/t4/items?limit=120'))")
    page.wait_for_timeout(100)
    assert page.locator("body.is-syncing").count() == 0
    assert page.locator("#wb-stream > *").count() == 121

    # Scrolling up while the earlier rows arrive keeps what is being read in place.
    page.evaluate("mobileBack()")
    page.evaluate("""() => { const v = qa.saved.get('/workbench/threads/t4/items?limit=120');
      qa.saved.set('/workbench/threads/t5/items?limit=120', JSON.parse(JSON.stringify(v))); }""")
    moved = row(5).evaluate("""async e => { e.click(); const s = document.getElementById('wb-stream');
      s.scrollTop = 40; await new Promise(r => requestAnimationFrame(r));
      const line = [...s.children].find(n => n.getBoundingClientRect().top > 200), top = line.getBoundingClientRect().top;
      while (!s.querySelector('[data-action=load-more]')) await new Promise(r => setTimeout(r, 30));
      return line.isConnected ? line.getBoundingClientRect().top - top : null; }""")
    assert moved is not None and abs(moved) < 2, moved

    # A group opens from its saved page too, in both layouts.
    page.evaluate("mobileBack()")
    page.evaluate("""() => qa.saved.set('/workbench/groups/g1/timeline?limit=40&detail=1', {group:qa.groups[0], members:[{threadId:'t0', backend:'claude'}],
      entries:Array.from({length:60}, (_, i) => ({id:'e' + i, threadId:'t0', kind:i % 2 ? 'agent' : 'user', at:i, order:i, text:'群里第 ' + i + ' 条'}))})""")
    page.locator('[data-action=select-group][data-id=g1]').evaluate(
        "e => { e.click(); window.group = document.getElementById('wb-body-slot').innerText; }")
    assert "群里第 59 条" in page.evaluate("group") and "群里第 3 条" not in page.evaluate("group")
    page.get_by_text("群里第 3 条", exact=True).wait_for(state="attached")

    # A saved page stays when the computer cannot be reached.
    page.evaluate("mobileBack()")
    page.evaluate("""() => { qa.saved.set('/workbench/threads/t3/items?limit=120', qa.page('t3', '断网也能看'));
      const send = KhAndroid.send; KhAndroid.send = (id, m, r) => r.includes('/t3/items') ? queueMicrotask(() => acceptWorkbench(id, false, '电脑未连接')) : send(id, m, r); }""")
    row(3).click()
    page.get_by_text("断网也能看").wait_for()
    page.locator("[data-action=retry-thread]").wait_for()
    # Without a saved page a group says it is loading, not that it is empty.
    page.evaluate("mobileBack()")
    page.evaluate("qa.saved.clear()")
    page.evaluate("void KhWorkbench.selectThread('t0')")
    page.evaluate("mobileBack()")
    page.locator('[data-action=select-group][data-id=g1]').evaluate(
        "e => { e.click(); window.group = document.getElementById('wb-body-slot').innerText; }")
    assert "正在读取对话" in page.evaluate("group") and "全员广播" not in page.evaluate("group"), page.evaluate("group")

    # A page of folded tool calls goes on with earlier messages until the screen is full.
    page.evaluate("mobileBack()")
    page.evaluate("""() => { const steps = {hasMore:true, items:Array.from({length:120}, (_, i) => (
        {id:'s' + i, order:i + 500, createdAt:i, type:'commandExecution', text:'pwd', status:'completed'}))};
      steps.items.push({id:'end', order:900, createdAt:900, type:'agentMessage', text:'最后一句'});
      qa.saved.set('/workbench/threads/t6/items?limit=120', steps); }""")
    row(6).click()
    page.evaluate("qa.release('/t6/', qa.saved.get('/workbench/threads/t6/items?limit=120'))")
    for _ in range(50):
        if page.evaluate("qa.log.some(r => r.includes('/t6/') && r.includes('before=500'))"): break
        page.wait_for_timeout(50)
    page.evaluate("""qa.release('before=500', {hasMore:true, oldestOrder:300, latestOrder:499, items:Array.from({length:60}, (_, i) => (
        {id:'o' + i, order:i + 300, createdAt:i, type:'agentMessage', text:'更早的第 ' + i + ' 句'}))})""")
    page.get_by_text("更早的第 59 句").wait_for()
    assert page.evaluate("(() => { const s = document.getElementById('wb-stream'); return s.scrollHeight - s.clientHeight - s.scrollTop < 2; })()")

    # The next start paints in the last theme before the app hands it over.
    page.evaluate("applyWorkbenchTheme({id:'wechat', tokens:{'--canvas':'#ededed'}})")
    page.reload()
    assert page.evaluate("[document.documentElement.dataset.skin, document.documentElement.style.getPropertyValue('--canvas')]") == ["wechat", "#ededed"]
    # Opened while the app is still signing in: the saved list appears as soon as it knows whose it is.
    page.evaluate("localStorage.setItem('qa-late', '1')")
    page.reload()
    page.wait_for_timeout(300)
    assert page.locator("[data-action=select-thread]").count() == 0 and page.locator("#mobile-status.is-offline").count() == 0
    page.evaluate("""() => { qa.saved.set('/workbench/bootstrap', {groups:[], threads:[{id:'t9', backend:'claude', title:'存着的列表', status:'idle', updatedAt:1}]});
      KhAndroid.workbenchScope = () => 'qa'; }""")
    page.get_by_text("存着的列表").wait_for()
    print("PASS conversations open from the phone's saved page", flush=True)
    browser.close()
