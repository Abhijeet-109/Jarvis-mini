import json, time, urllib.request

for _ in range(40):
    try:
        r = urllib.request.urlopen('http://127.0.0.1:8080/health', timeout=2)
        if r.status == 200:
            print('SERVER READY!', flush=True)
            break
    except Exception:
        time.sleep(2)
else:
    raise SystemExit('Server did not become healthy in time')

sys_p = open(r'D:\N8N Automations\Jarvis\brain\spec\system_prompt.txt', encoding='utf-8').read().strip()
for q in ['Jarvis, turn on the torch', 'what is my battery', 'yesterday I turned the torch on', 'torch band karo']:
    body = json.dumps({
        'messages': [{'role': 'system', 'content': sys_p}, {'role': 'user', 'content': q}],
        'temperature': 0.0, 'max_tokens': 64, 'stop': ['<turn|>', '\n']
    }).encode('utf-8')
    req = urllib.request.Request('http://127.0.0.1:8080/v1/chat/completions', data=body, headers={'Content-Type': 'application/json'})
    t0 = time.time()
    resp = json.loads(urllib.request.urlopen(req, timeout=120).read().decode('utf-8'))
    ms = int((time.time() - t0) * 1000)
    ans = resp['choices'][0]['message']['content']
    timings = resp.get('timings', {})
    tps = timings.get('predicted_per_second', 0)
    print(f'USER: {q}\n  JARVIS ({ms} ms | {tps:.1f} tok/s): {ans}', flush=True)
