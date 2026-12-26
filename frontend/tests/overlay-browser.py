from playwright.sync_api import sync_playwright
import os,json
URL=os.environ.get('PIGHEALTH_WEB_URL','http://127.0.0.1:5173/').rstrip('/')+'/'
with sync_playwright() as p:
 browser=p.chromium.launch(channel='chrome',headless=True)
 page=browser.new_page(viewport={'width':1366,'height':768})
 errors=[]; downloads=[]
 page.on('pageerror',lambda e:errors.append(str(e)[:200]))
 page.on('download',lambda d:downloads.append(d.suggested_filename))
 def modal(title):
  return page.locator('.el-dialog:visible, .el-drawer:visible').filter(has=page.get_by_role('heading',name=title,exact=True)).last
 def dims(m):
  return m.evaluate("""e=>{const r=e.getBoundingClientRect(),body=e.querySelector(':scope > .el-dialog__body,:scope > .el-drawer__body'),footer=e.querySelector(':scope > .el-dialog__footer,:scope > .el-drawer__footer');const f=footer?.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height,vw:innerWidth,vh:innerHeight,bodyH:body?.clientHeight,bodyS:body?.scrollHeight,footer:f?.bottom,overflow:document.documentElement.scrollWidth-innerWidth}}""")
 def toggle(m,expand=True):
  m.get_by_role('button',name='全屏' if expand else '还原窗口',exact=True).click()
  page.wait_for_timeout(400)
  return dims(m)
 def check_max(m):
  d=toggle(m)
  assert abs(d['w']-d['vw'])<=1 and abs(d['h']-d['vh'])<=1 and abs(d['x'])<=1 and abs(d['y'])<=1,d
  assert d['overflow']==0 and (d['footer'] is None or d['footer']<=d['vh']+1),d
  return d
 def close(m):
  m.locator('.el-dialog__headerbtn,.el-drawer__close-btn').click()
  m.wait_for(state='hidden')
 page.goto(URL+'tests/overlay-browser.html')
 page.get_by_role('button',name='open dialog').click()
 dialog=modal('测试弹窗')
 dialog.wait_for(); page.wait_for_timeout(400); orig=dims(dialog)
 dialog.get_by_placeholder('fixture field').fill('keep me')
 maxd=check_max(dialog); assert maxd['bodyS']>maxd['bodyH']
 dialog.get_by_role('button',name='nested',exact=True).click()
 child=modal('内层弹窗')
 child.wait_for(); page.wait_for_timeout(400); child_orig=dims(child)
 check_max(child)
 assert dialog.locator(':scope > header > .mz-overlay-heading .mz-overlay-expand').get_attribute('aria-pressed')=='true'
 restored=toggle(child,False);assert abs(restored['w']-child_orig['w'])<=1
 page.keyboard.press('Escape');child.wait_for(state='hidden');assert dialog.is_visible()
 restored=toggle(dialog,False);assert abs(restored['w']-orig['w'])<=1 and dialog.get_by_placeholder('fixture field').input_value()=='keep me'
 dialog.get_by_role('button',name='busy toggle').click();assert dialog.locator('.el-dialog__headerbtn').count()==0
 check_max(dialog);page.keyboard.press('Escape');assert dialog.is_visible()
 dialog.get_by_role('button',name='busy toggle').click();close(dialog)
 page.get_by_role('button',name='open dialog').click();dialog.wait_for();page.wait_for_timeout(400);assert dialog.get_by_role('button',name='全屏',exact=True).is_visible();close(dialog)
 print('dialog',json.dumps({'normal':orig,'max':maxd,'restore':restored}),flush=True)
 for label,title in [('open drawer','右抽屉'),('open left','左抽屉'),('open bottom','下抽屉')]:
  page.get_by_role('button',name=label).click();m=modal(title);m.wait_for();page.wait_for_timeout(400)
  orig=dims(m);mx=check_max(m);restored=toggle(m,False)
  assert abs(orig['w']-restored['w'])<=1 and abs(orig['h']-restored['h'])<=1,(orig,restored)
  print(label,json.dumps({'normal':orig,'max':mx,'restore':restored}),flush=True);close(m)
 # Actual user-visible message confirmation, safe cancellation, and all currently used prompt options.
 page.get_by_role('button',name='open confirm').click();m=modal('确认框');m.wait_for();check_max(m)
 assert page.locator('#result').inner_text()=='none';m.get_by_role('button',name='放弃').click();m.wait_for(state='hidden')
 assert page.locator('#result').inner_text()=='cancel'
 page.get_by_role('button',name='open confirm').click();m.wait_for();m.get_by_role('button',name='接受').click();m.wait_for(state='hidden');assert page.locator('#result').inner_text()=='confirm'
 page.get_by_role('button',name='open prompt').click();m=modal('输入框');m.wait_for();check_max(m)
 m.get_by_role('button',name='接受').click();m.get_by_text('请输入1–240字').wait_for();field=m.get_by_role('textbox')
 field.fill('保留原因');toggle(m,False);assert field.input_value()=='保留原因'
 m.get_by_role('button',name='接受').click();m.wait_for(state='hidden');assert page.locator('#result').inner_text()=='保留原因'
 page.get_by_role('button',name='open pattern').click();m=modal('正则输入框');m.wait_for();m.get_by_role('button',name='接受').click();m.get_by_text('请输入1–200字').wait_for()
 m.get_by_placeholder('输入原因').fill('valid');m.get_by_placeholder('输入原因').press('Enter');m.wait_for(state='hidden');assert page.locator('#result').inner_text()=='valid'
 page.get_by_role('button',name='open confirm').click();modal('确认框').wait_for();page.keyboard.press('Escape');modal('确认框').wait_for(state='hidden');assert page.locator('#result').inner_text()=='cancel'
 print('message flow passed',flush=True)
 page.set_viewport_size({'width':390,'height':844})
 page.get_by_role('button',name='open dialog').click();dialog.wait_for();check_max(dialog)
 button=dialog.get_by_role('button',name='还原窗口',exact=True).bounding_box();assert button['width']>=44 and button['height']>=44,button
 close(dialog)
 page.get_by_role('button',name='open drawer').click();m=modal('右抽屉');m.wait_for();check_max(m);close(m)
 print('390px fixture passed',flush=True)
 # Live actual knowledge base document preview (optional local demo).
 if not os.environ.get('PIGHEALTH_QA_ADMIN_PASSWORD'):
  assert not errors and not downloads,(errors,downloads)
  browser.close()
  raise SystemExit(0)
 page.set_viewport_size({'width':1366,'height':768});page.goto(URL+'workspace')
 page.get_by_placeholder('账号').fill('demo_admin');page.get_by_placeholder('密码').fill(os.environ['PIGHEALTH_QA_ADMIN_PASSWORD']);page.get_by_role('button',name='登录',exact=True).click()
 page.get_by_role('menuitem',name='知识库',exact=True).click(timeout=30000)
 page.get_by_role('button',name='入库详情',exact=True).first.click(timeout=20000)
 drawer=modal('入库详情');drawer.wait_for();check_max(drawer)
 drawer.get_by_role('button',name='预览原件',exact=True).click()
 pdf=page.locator('.el-dialog:visible').last;scroll=pdf.locator('.pdf-scroll')
 scroll.wait_for(timeout=30000)
 page.wait_for_function("""()=>{const c=document.querySelector('.pdf-page[data-page="1"] canvas');return c&&c.width>0&&!c.parentElement.querySelector('.pdf-placeholder')}""",timeout=30000)
 initial=scroll.evaluate('e=>({w:e.clientWidth,h:e.clientHeight})')
 mx=check_max(pdf);page.wait_for_timeout(500)
 maximized=scroll.evaluate('e=>({w:e.clientWidth,h:e.clientHeight})');assert maximized['w']>initial['w'] and maximized['h']>initial['h'],(initial,maximized)
 scroll.evaluate('e=>e.scrollTop=1500');page.wait_for_timeout(80);assert scroll.evaluate("e=>e.hasAttribute('data-mz-scroll-active')");page.wait_for_timeout(200);assert not scroll.evaluate("e=>e.hasAttribute('data-mz-scroll-active')")
 page.get_by_role('button',name='放大 PDF').click();page.wait_for_timeout(500)
 assert pdf.locator('.pdf-controls').get_by_text('125%',exact=True).is_visible()
 toggle(pdf,False);assert pdf.locator('.pdf-controls').get_by_text('125%',exact=True).is_visible()
 assert drawer.get_by_role('button',name='还原窗口',exact=True).is_visible()
 page.set_viewport_size({'width':390,'height':844});page.wait_for_timeout(400);check_max(pdf)
 page.get_by_role('button',name='放大 PDF').click();page.wait_for_timeout(500)
 horizontal=scroll.evaluate("""async e=>{e.scrollLeft=80;await new Promise(r=>setTimeout(r,70));let active=e.hasAttribute('data-mz-scroll-active'),x=e.scrollLeft;await new Promise(r=>setTimeout(r,230));return {active,x,idle:!e.hasAttribute('data-mz-scroll-active')}}""")
 assert horizontal['active'] and horizontal['x']>0 and horizontal['idle'],horizontal
 print('live PDF',json.dumps({'normal':initial,'max':maximized,'horizontal':horizontal,'errors':errors,'downloads':downloads}),flush=True)
 pdf.get_by_role('button',name='关闭',exact=True).click();pdf.wait_for(state='hidden')
 page.set_viewport_size({'width':1366,'height':768});close(drawer)
 page.get_by_role('button',name='退出登录').click();page.get_by_role('button',name='登录',exact=True).wait_for()
 assert not errors and not downloads,(errors,downloads)
 browser.close()