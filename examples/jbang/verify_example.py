"""Bounded loopback protocol fixtures. No production traffic, models or tool invocations."""
import argparse
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import signal
import subprocess
import threading
import time
import unittest

SOURCE_DIRECTORY = Path(__file__).resolve().parent
ALLOWED_METADATA_METHOD_SET = {'initialize', 'notifications/initialized', 'tools/list'}


class MetadataExampleTest(unittest.TestCase):
    def run_example(self, *command_argument_list):
        process = subprocess.Popen([self.jbang_path, '--offline', 'ShopNobiToolInspector.java', *command_argument_list],
            cwd=SOURCE_DIRECTORY, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, start_new_session=True)
        try:
            stdout, stderr = process.communicate(timeout=30)
        except subprocess.TimeoutExpired:
            os.killpg(process.pid, signal.SIGKILL)
            stdout, stderr = process.communicate()
            self.fail('Example exceeded 30 second local process bound')
        return dict(exit_code=process.returncode, stdout=stdout, stderr=stderr)

    @contextmanager
    def serve_fixture(self, scenario='json'):
        observation_list = []
        class MetadataHandler(BaseHTTPRequestHandler):
            def log_message(self, *log_argument_list):
                pass

            def do_POST(self):
                packet = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
                observation_list.append(dict(http_method='POST', path=self.path, packet=packet,
                    session=self.headers.get('Mcp-Session-Id')))
                if self.path != '/v1/shop/mcp' or packet.get('method') not in ALLOWED_METADATA_METHOD_SET:
                    self.send_error(405); return
                if scenario == 'rate_limit':
                    self.send_error(429); return
                if scenario == 'timeout':
                    time.sleep(7); return
                if packet['method'] == 'notifications/initialized':
                    self.send_response(202); self.end_headers(); return
                result = self.build_metadata_result(packet, scenario)
                payload = json.dumps(dict(jsonrpc='2.0', id=packet['id'], result=result)).encode()
                if scenario == 'malformed': payload = b'{not json'
                if scenario == 'oversized': payload = b' ' * (270 * 1024) + payload
                content_type = 'application/json'
                if scenario == 'sse':
                    payload = b'event: message\ndata: ' + payload + b'\n\n'; content_type = 'text/event-stream'
                self.send_response(200); self.send_header('Content-Type', content_type)
                self.send_header('Content-Length', str(len(payload))); self.send_header('Mcp-Session-Id', 'fixture-session')
                self.end_headers()
                try: self.wfile.write(payload)
                except (BrokenPipeError, ConnectionResetError): pass

            def do_GET(self):
                observation_list.append(dict(http_method='GET')); self.send_error(405)

            def do_DELETE(self):
                observation_list.append(dict(http_method='DELETE', session=self.headers.get('Mcp-Session-Id')))
                self.send_error(405)

            def build_metadata_result(self, packet, scenario):
                if packet['method'] == 'initialize':
                    return dict(protocolVersion='2025-03-26', capabilities={} if scenario == 'no_tools' else {'tools': {}},
                        serverInfo=dict(name='metadata-fixture', version='1.0'))
                return dict(tools=[dict(name='fixture_tool', description='Useful metadata\u001b[31m only',
                    inputSchema=dict(type='object', properties={'query': {'type': 'string'}}))])
        server = ThreadingHTTPServer(('127.0.0.1', 0), MetadataHandler)
        thread = threading.Thread(target=server.serve_forever, daemon=True); thread.start()
        try: yield 'http://127.0.0.1:' + str(server.server_port) + '/v1/shop/mcp', observation_list
        finally:
            server.shutdown(); server.server_close(); thread.join(timeout=2)
            self.assertFalse(thread.is_alive())

    def test_list_metadata_over_json_and_sse(self):
        for scenario in ('json', 'sse'):
            with self.subTest(scenario=scenario), self.serve_fixture(scenario) as (endpoint, observation_list):
                outcome = self.run_example('--fixture', endpoint)
                self.assertEqual(0, outcome['exit_code'], outcome)
                self.assertIn('fixture_tool', outcome['stdout']); self.assertIn('inputSchema:', outcome['stdout'])
                self.assertNotIn('\u001b', outcome['stdout'])
                self.assertEqual(['initialize', 'notifications/initialized', 'tools/list'],
                    [entry['packet']['method'] for entry in observation_list if entry['http_method'] == 'POST'])
                self.assertFalse(observation_list[0]['packet']['params']['capabilities'])
                self.assertEqual('fixture-session', next(entry['session'] for entry in observation_list
                    if entry.get('packet', {}).get('method') == 'tools/list'))
                self.assertNotIn('GET', [entry['http_method'] for entry in observation_list])

    def test_stop_on_protocol_and_http_failures(self):
        for scenario in ('no_tools', 'malformed', 'rate_limit', 'oversized'):
            with self.subTest(scenario=scenario), self.serve_fixture(scenario) as (endpoint, observation_list):
                outcome = self.run_example('--fixture', endpoint)
                self.assertNotEqual(0, outcome['exit_code'], outcome)
                self.assertIn('No product tool was called.', outcome['stderr'])
                self.assertEqual(['initialize'], [entry['packet']['method'] for entry in observation_list
                    if entry['http_method'] == 'POST' and entry['packet']['method'] != 'notifications/initialized'])
                self.assertNotIn('tools/call', str(observation_list))

    def test_bound_read_timeout(self):
        with self.serve_fixture('timeout') as (endpoint, observation_list):
            outcome = self.run_example('--fixture', endpoint)
            self.assertNotEqual(0, outcome['exit_code'], outcome)
            self.assertEqual(['initialize'], [entry['packet']['method'] for entry in observation_list if entry['http_method'] == 'POST'])

    def test_reject_other_endpoints_before_network(self):
        for endpoint in ('https://example.com/v1/shop/mcp', 'http://localhost:1234/v1/shop/mcp',
                'http://127.0.0.1:1234/other', 'http://127.0.0.1:1234/v1/shop/mcp?secret=x'):
            with self.subTest(endpoint=endpoint):
                self.assertNotEqual(0, self.run_example('--fixture', endpoint)['exit_code'])

    def test_show_help_and_local_alias(self):
        self.assertEqual(0, self.run_example('--help')['exit_code'])
        alias = subprocess.run([self.jbang_path, '--offline', 'shop-nobi-tools', '--help'], cwd=SOURCE_DIRECTORY,
            text=True, capture_output=True, timeout=30)
        self.assertEqual(0, alias.returncode, alias.stderr)
        self.assertIn('no API key or model', alias.stdout)


def run_checks():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jbang', required=True)
    command_options = parser.parse_args()
    MetadataExampleTest.jbang_path = str(Path(command_options.jbang).resolve(strict=True))
    outcome = unittest.TextTestRunner(verbosity=2).run(unittest.defaultTestLoader.loadTestsFromTestCase(MetadataExampleTest))
    raise SystemExit(not outcome.wasSuccessful())


if __name__ == '__main__':
    run_checks()
