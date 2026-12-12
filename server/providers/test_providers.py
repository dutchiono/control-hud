import datetime as dt
import json
import os
import pathlib
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from urllib.error import HTTPError
import providers as p

NOW = dt.datetime(2026, 12, 12, 15, tzinfo=p.UTC)

class Tests(unittest.TestCase):
    def test_default_no_outbound(self):
        def unexpected(*args):
            self.fail('No probes should run by default')
        rows = p.snapshot(NOW, {}, unexpected)['providers']
        self.assertEqual([r['id'] for r in rows], ['claude','grok','hermes'])
        self.assertTrue(all(r['state']=='unavailable' and 'meters' not in r for r in rows))

    def test_claude_export_ignores_private_fields_and_expired(self):
        row = p.capture_claude({'session_id':'private', 'transcript_path':'secret',
             'rate_limits': {'five_hour': {'used_percentage':23.5, 'resets_at':int(NOW.timestamp())+60},
                             'seven_day': {'used_percentage':5, 'resets_at':int(NOW.timestamp())-60},
                             'spend_limit': {'used_percentage':1}}}, NOW)
        self.assertEqual(row['meters'], [{'label':'Claude Code 5-hour','remainingPercent':76,
                                         'resetAt':'2026-12-12T15:01:00Z'}])
        self.assertNotIn('private',json.dumps(row))
        with tempfile.TemporaryDirectory() as tmp:
            path=pathlib.Path(tmp)/'claude.json'
            p.write_sample(path,row)
            self.assertEqual(path.stat().st_mode & 0o777, 0o600)
            self.assertEqual(p.read_sample(path,NOW)['meters'],row['meters'])
            self.assertIsNone(p.read_sample(path,NOW+dt.timedelta(hours=1)))
            self.assertNotIn('meters',p.read_sample(path,NOW+dt.timedelta(minutes=2)))
            path.chmod(0o644)
            with self.assertRaises(ValueError):
                p.read_sample(path,NOW)

    def test_provider_scopes(self):
        seen=[]
        def req(url, headers=None):
            seen.append((url,headers))
            if url.startswith('https://api.anthropic.com/'):
                return {'has_more':False,'data':[{'results':[dict(uncached_input_tokens=4,
                    cache_read_input_tokens=7,output_tokens=12)]}]}
            if 'api.x.ai' in url:
                return {'models':[{'id':'a'},{'id':'a'},{'id':'b'}], 'unrequested':'private'}
            if url=='http://127.0.0.1:8642/health':
                return {'status':'ok','internal':'private'}
            self.fail('opener called outside allowed URLs')
        rows = p.snapshot(NOW, {'ANTHROPIC_ADMIN_API_KEY':'TEST_A','XAI_API_KEY':'TEST_X','HUD_HERMES_PORT':'8642'}, req)['providers']
        self.assertTrue(all(r['state']=='available' and 'meters' not in r for r in rows))
        self.assertIn('starting_at=2026-12-11T00%3A00%3A00Z',seen[0][0])
        self.assertEqual(seen[0][1]['x-api-key'],'TEST_A')
        self.assertEqual(seen[1][1]['Authorization'],'Bearer TEST_X')
        self.assertIsNone(seen[2][1])
        self.assertEqual(rows[0]['metrics'][-1]['value'],'2026-12-11')
        self.assertEqual(rows[1]['metrics'][0]['value'],'2')
        self.assertNotIn('private',json.dumps(rows))
        self.assertNotIn('TEST_',json.dumps(rows))

    def test_malformed_input_never_infers(self):
        row = p.claude(NOW, {'ANTHROPIC_ADMIN_API_KEY':'X'}, lambda *_:{'has_more':True,'data':[]})
        self.assertEqual(row['state'],'unavailable')
        row = p.hermes(NOW, {'HUD_HERMES_PORT':'8642/elsewhere'}, lambda *_:self.fail('network'))
        self.assertEqual(row['state'],'unavailable')
        row = p.grok(NOW, {'XAI_API_KEY':'missing'}, lambda *_:{'invalid':None})
        self.assertEqual(row['state'],'unavailable')

    def test_no_redirect_and_only_get_with_fake_hermes(self):
        calls=[]
        class Fake(BaseHTTPRequestHandler):
            def log_message(self,*a): pass
            def do_GET(self):
                calls.append(self.path)
                if self.path=='/health':
                    self.send_response(200); self.end_headers(); self.wfile.write(b'{"status":"ok"}')
                else:
                    self.send_response(302); self.send_header('Location','/leak'); self.end_headers()
        with ThreadingHTTPServer(('127.0.0.1',0), Fake) as server:
            th=threading.Thread(target=server.serve_forever,daemon=True);th.start()
            port=server.server_address[1]
            self.assertEqual(p.hermes(NOW, {'HUD_HERMES_PORT':str(port)}, p.get)['state'],'available')
            with self.assertRaises(HTTPError):
                p.get(f'http://127.0.0.1:{port}/redirect',{'Authorization':'Bearer FAKE'})
            self.assertEqual(calls,['/health','/redirect'])
            server.shutdown();th.join()

if __name__=='__main__':
    unittest.main()
