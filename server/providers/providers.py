#!/usr/bin/env python3
"""Explicit, one-shot read-only probes; no subscriptions, jobs, or credential discovery."""
import argparse
import datetime as dt
import json
import math
import os
import pathlib
import stat
import sys
import tempfile
import urllib.parse
import urllib.request

UTC = dt.timezone.utc
CALL_LIMIT = 2_000_000
SAMPLE_LIMIT = 4096
LABELS = {'claude': 'Claude', 'grok': 'Grok', 'hermes': 'Hermes'}
WINDOWS = {'five_hour': 'Claude Code 5-hour', 'seven_day': 'Claude Code 7-day'}


def timestamp(now):
    return now.astimezone(UTC).isoformat(timespec='seconds').replace('+00:00', 'Z')


def parse_time(value):
    if not isinstance(value, str) or len(value) > 30:
        raise ValueError()
    out = dt.datetime.fromisoformat(value.replace('Z', '+00:00'))
    if out.tzinfo is None:
        raise ValueError()
    return out


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def get(url, headers=None):
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    request = urllib.request.Request(url, headers=headers or {}, method='GET')
    with opener.open(request, timeout=4) as response:
        payload = response.read(CALL_LIMIT + 1)
    if len(payload) > CALL_LIMIT:
        raise ValueError()
    decoded = json.loads(payload)
    if not isinstance(decoded, dict):
        raise ValueError()
    return decoded


def credential(name, env):
    value, file = env.get(name, ''), env.get(name + '_FILE', '')
    if value and file:
        raise ValueError()
    if file:
        fd = os.open(file, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
        with os.fdopen(fd, 'r', encoding='ascii') as source:
            info = os.fstat(source.fileno())
            if not stat.S_ISREG(info.st_mode) or info.st_uid != os.geteuid() or info.st_mode & 0o077:
                raise ValueError()
            value = source.read(513).rstrip('\r\n')
    if len(value) > 512 or any(ord(c) < 33 or ord(c) > 126 for c in value):
        raise ValueError()
    return value


def base(id, now, state='unavailable', note='', source=None):
    row = dict(id=id, label=LABELS[id], observedAt=timestamp(now), state=state)
    if note:
        row['note'] = note
    if source:
        row['source'] = source
    return row


def capture_claude(data, now):
    windows = data.get('rate_limits', {}) if isinstance(data, dict) else {}
    meters = []
    if isinstance(windows, dict):
        for key, label in WINDOWS.items():
            measured = windows.get(key)
            if not isinstance(measured, dict):
                continue
            used = measured.get('used_percentage')
            if type(used) not in (int, float) or not (0 <= used <= 100):
                continue
            reset = measured.get('resets_at')
            meter = dict(label=label, remainingPercent=max(0, 100 - math.ceil(used)))
            if type(reset) is int and 0 < reset <= 4102444800:
                deadline = dt.datetime.fromtimestamp(reset, UTC)
                if deadline <= now:
                    continue
                meter['resetAt'] = timestamp(deadline)
            meters.append(meter)
    row = base('claude', now, 'available' if meters else 'unavailable',
               'Claude Code plan windows only.' if meters else 'No plan windows in this Claude Code sample.',
               'Claude Code status line')
    if meters:
        row['meters'] = meters
    return row


def write_sample(path, row):
    path = pathlib.Path(path)
    info = path.parent.stat()
    if info.st_uid != os.geteuid() or info.st_mode & 0o077:
        raise ValueError('Sample directory must be private and owned by this process')
    with tempfile.NamedTemporaryFile(mode='w', dir=path.parent, prefix='.miono-', delete=False) as temp:
        try:
            json.dump(row, temp, separators=(',', ':'))
            temp.close()
            os.replace(temp.name, path)
        finally:
            pathlib.Path(temp.name).unlink(missing_ok=True)


def write_snapshot(path, payload, share_group=False):
    path = pathlib.Path(path)
    if not path.is_absolute():
        raise ValueError()
    parent = path.parent.lstat()
    if not stat.S_ISDIR(parent.st_mode) or parent.st_uid != os.geteuid() or parent.st_mode & 0o027:
        raise ValueError()
    raw = json.dumps(payload, separators=(',', ':')).encode()
    if len(raw) > 8192:
        raise ValueError()
    with tempfile.NamedTemporaryFile(dir=path.parent, prefix='.hud-', delete=False) as temp:
        try:
            temp.write(raw)
            temp.flush()
            os.fsync(temp.fileno())
            if share_group:
                os.fchmod(temp.fileno(), 0o640)
            temp.close()
            os.replace(temp.name, path)
        finally:
            pathlib.Path(temp.name).unlink(missing_ok=True)


def read_sample(path, now):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, 'rb') as f:
        info = os.fstat(f.fileno())
        if not stat.S_ISREG(info.st_mode) or info.st_uid != os.geteuid() or info.st_mode & 0o077:
            raise ValueError()
        raw = f.read(SAMPLE_LIMIT + 1)
    if len(raw) > SAMPLE_LIMIT:
        raise ValueError()
    row = json.loads(raw)
    as_of = parse_time(row['observedAt'])
    if not dt.timedelta(seconds=-30) <= now - as_of <= dt.timedelta(minutes=30):
        return None
    sanitized = base('claude', as_of, 'unavailable', 'No current Claude Code plan windows.', 'Claude Code status line')
    meters = []
    for item in row.get('meters', [])[:2]:
        label, remaining = item.get('label'), item.get('remainingPercent')
        if label not in WINDOWS.values() or any(m['label'] == label for m in meters):
            continue
        if type(remaining) is not int or not 0 <= remaining <= 100:
            continue
        meter = dict(label=label, remainingPercent=remaining)
        if 'resetAt' in item:
            reset = parse_time(item['resetAt'])
            if reset <= now:
                continue
            meter['resetAt'] = timestamp(reset)
        meters.append(meter)
    if meters:
        sanitized.update(state='available', meters=meters, note='Claude Code plan windows only.')
    return sanitized


def claude_api(now, key, request):
    stop = now.replace(hour=0, minute=0, second=0, microsecond=0)
    start = stop - dt.timedelta(days=1)
    url = 'https://api.anthropic.com/v1/organizations/usage_report/messages?' + urllib.parse.urlencode(
        dict(starting_at=timestamp(start), ending_at=timestamp(stop), bucket_width='1d'))
    data = request(url, {'x-api-key': key, 'anthropic-version': '2023-06-01'})
    if data.get('has_more') is not False or not isinstance(data.get('data'), list):
        raise ValueError()
    fields = ('uncached_input_tokens', 'cache_read_input_tokens', 'output_tokens')
    total = {k: 0 for k in fields}
    for bucket in data['data']:
        for entry in bucket['results']:
            for field in fields:
                n = entry[field]
                if type(n) is not int or not 0 <= n <= 10**18:
                    raise ValueError()
                total[field] += n
    return [dict(label=label, value=f'{total[field]:,}') for field,label in zip(fields,(
        'API new input tokens', 'API cache-read input tokens', 'API output tokens'))] + [
        dict(label='API report day (UTC)', value=start.date().isoformat())]


def claude(now, env, request):
    row = base('claude', now, note='No fresh Claude Code sample or API report configured.')
    path = env.get('HUD_CLAUDE_SAMPLE')
    if path:
        try:
            row = read_sample(path, now) or base('claude', now, note='Claude Code sample is stale.', source='Claude Code status line')
        except (OSError, ValueError, TypeError, KeyError, AttributeError):
            row = base('claude', now, note='Claude Code sample unavailable.', source='Claude Code status line')
    try:
        key = credential('ANTHROPIC_ADMIN_API_KEY', env)
        if key:
            row['metrics'] = claude_api(now, key, request)
            if row.get('meters'):
                row.update(source='Claude Code status line + Claude API', note='Plan windows and API team totals are separate.')
            else:
                row = {**base('claude', now, 'available', 'Claude API team usage only; no plan quota.', 'Claude API usage report'), 'metrics': row['metrics']}
    except (OSError, ValueError, TypeError, KeyError, AttributeError):
        if not row.get('meters'):
            row = base('claude', now, note='Claude API report unavailable.', source='Claude API usage report')
        else:
            row.update(state='degraded', note='Claude Code sample shown; Claude API report unavailable.')
    return row


def grok(now, env, request):
    source = 'Grok API model list'
    try:
        key = credential('XAI_API_KEY', env)
        if not key:
            return base('grok', now, note='No Grok API key configured. Consumer plan quota is not exposed by this adapter.')
        result = request('https://api.x.ai/v1/language-models', {'Authorization': 'Bearer ' + key})
        models = result.get('models')
        if not isinstance(models, list) or any(not isinstance(x, dict) or not isinstance(x.get('id'), str) for x in models):
            raise ValueError()
        count = len({m['id'] for m in models})
        row = base('grok', now, 'available' if count else 'degraded',
                   'Grok API access only; not consumer quota or spend.', source)
        row['metrics'] = [dict(label='Accessible language models', value=str(count))]
        return row
    except (OSError, ValueError, TypeError, KeyError):
        return base('grok', now, note='Grok API access could not be verified.', source=source)


def hermes(now, env, request):
    source = 'Hermes loopback health'
    port = env.get('HUD_HERMES_PORT')
    if not port:
        return base('hermes', now, note='No local Hermes API health port configured.')
    try:
        if not port.isascii() or not port.isdigit() or not 1 <= int(port) <= 65535:
            raise ValueError()
        result = request(f'http://127.0.0.1:{int(port)}/health')
        if result.get('status') != 'ok':
            return base('hermes', now, 'degraded', 'Gateway did not report healthy; no agent or provider quota inferred.', source)
        return base('hermes', now, 'available', 'Gateway reachable. Agent jobs and LLM quota were not checked.', source)
    except (OSError, ValueError, TypeError):
        return base('hermes', now, note='Gateway health could not be verified.', source=source)


def snapshot(now=None, env=None, request=get):
    now = dt.datetime.now(UTC) if now is None else now
    env = os.environ if env is None else env
    return {'providers': [fn(now, env, request) for fn in (claude, grok, hermes)]}


def main():
    p = argparse.ArgumentParser()
    mode = p.add_mutually_exclusive_group()
    mode.add_argument('--capture-claude-statusline', metavar='PRIVATE_FILE')
    mode.add_argument('--output', metavar='ABSOLUTE_PRIVATE_FILE')
    p.add_argument('--group-readable', action='store_true', help='Use mode 0640 for a trusted shared group')

    args = p.parse_args()
    if args.capture_claude_statusline:
        try:
            raw = sys.stdin.buffer.read(65537)
            if len(raw) > 65536:
                raise ValueError()
            sample = capture_claude(json.loads(raw), dt.datetime.now(UTC))
            write_sample(args.capture_claude_statusline, sample)
            print('Claude Code')
        except (ValueError, OSError, TypeError):
            print('Claude Code (HUD sample unavailable)')
            return 1
    elif args.output:
        try:
            write_snapshot(args.output, snapshot(), args.group_readable)
        except (OSError, ValueError):
            print('Provider snapshot not installed.', file=sys.stderr)
            return 1
    else:
        print(json.dumps(snapshot(), separators=(',', ':')))
    return 0


if __name__ == '__main__':
    sys.exit(main())
