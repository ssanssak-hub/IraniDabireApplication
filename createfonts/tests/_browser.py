# کمک‌تابع مشترک t3/t6/t13: استودیو را در Chromium بالا می‌آورد
import base64, contextlib, functools, http.server, os, socketserver, threading
from playwright.sync_api import sync_playwright

WEB = os.environ.get('FS_WEB', os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'web'))
FONT = os.environ.get('FS_TEST_FONT') or '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'


class Quiet(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a):
        pass


def b64(path):
    with open(path, 'rb') as f:
        return base64.b64encode(f.read()).decode()


@contextlib.contextmanager
def studio(font=FONT):
    """(page, errors) با فونتِ بازشده."""
    srv = socketserver.TCPServer(('127.0.0.1', 0), functools.partial(Quiet, directory=WEB))
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    errors = []
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(args=['--font-render-hinting=none'])  # بدون hinting تا روی همهٔ ماشین‌ها یکسان باشد
            page = browser.new_page(viewport={'width': 420, 'height': 900})
            page.route('**/__host/host.js', lambda r: r.fulfill(body='', content_type='application/javascript'))
            page.on('pageerror', lambda e: errors.append('pageerror: ' + str(e)))
            page.on('console', lambda m: errors.append('console: ' + m.text) if m.type == 'error' and '__host' not in m.text else None)
            page.goto('http://127.0.0.1:%d/index.html' % srv.server_address[1])
            page.wait_for_function('window.StudioDebug')
            page.evaluate("async b => { await StudioDebug.openBytes(Uint8Array.from(atob(b), c => c.charCodeAt(0)), 'test.ttf'); }", b64(font))
            page.wait_for_function('StudioDebug.S.font')
            page.wait_for_timeout(500)
            page.evaluate('StudioApp.closeModal()')
            yield page, errors
            browser.close()
    finally:
        srv.shutdown()
        srv.server_close()
