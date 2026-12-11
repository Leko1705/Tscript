# Runs the exported reference tests (see extract.mjs) with the Tscript runtime and writes report.txt.
# usage: python3 run.py <directory with cases/> <tscript launcher> [test numbers...]
import os, sys, json, subprocess, concurrent.futures, collections
base = os.path.abspath(sys.argv[1])
cases = sorted(d for d in os.listdir(base + '/cases'))
BIN = sys.argv[2]
only = sys.argv[3:]
def run(case):
    d = base + '/cases/' + case
    expect = open(d + '/expect.txt').read().splitlines()
    name = case + ' ' + expect[0][5:]
    if 'flag input' in expect: return (name, 'skipped (input)', '')
    if 'flag events' in expect: return (name, 'skipped (events)', '')
    prints = ''; end = 'finished'; experr = False
    for l in expect:
        if l.startswith('print '): prints += json.loads(l[6:]) + '\n'
        elif l.startswith('error'): experr = True
        elif l.startswith('end '): end = l[4:]
    proj = d + '/tscript.toml'
    open(proj, 'w').write('[package]\nsrc = "."\n\n[run]\nmain = "main"\njit = false\n')
    os.makedirs(d + '/out', exist_ok=True)
    env = dict(os.environ); env['JAVA_OPTS'] = '-Xmx256m -Djava.awt.headless=true -Dtscript.storage=' + d + '/storage.json'
    try:
        p = subprocess.run([BIN, 'run', proj], capture_output=True, timeout=20, env=env)
    except subprocess.TimeoutExpired as e:
        return (name, 'timeout', '')
    out = p.stdout.decode('utf-8', 'replace'); err = '\n'.join(l for l in p.stderr.decode('utf-8','replace').splitlines() if not l.startswith('Picked up'))
    detail = 'expected prints:\n%sgot:\n%sstderr:\n%s\nexit %d\nexpected %s' % (prints, out, err, p.returncode, expect[1:])
    if 'Exception' in err or 'Internal Error' in err: return (name, 'crash', detail)
    compile_err = err.startswith('compile error')
    failed = p.returncode != 0 or err.strip() != ''
    if end == 'parsing failed':
        if compile_err: return (name, 'pass', '')
        return (name, 'error (runtime instead of compile)' if failed else 'fail (no error)', detail)
    if compile_err:
        return (name, 'error (compile instead of runtime)' if (experr or end == 'error') else 'fail (compile error)', detail)
    if experr or end == 'error':
        if not failed: return (name, 'fail (no error)', detail)
        return (name, 'pass' if out == prints else 'fail (prints)', detail)
    if failed: return (name, 'fail (error)', detail)
    return (name, 'pass' if out == prints else 'fail (prints)', detail)
sel = [c for c in cases if not only or c in only]
with concurrent.futures.ThreadPoolExecutor(6) as ex:
    results = list(ex.map(run, sel))
counts = collections.Counter(r[1] for r in results)
with open(base + '/report.txt', 'w') as f:
    f.write(str(dict(counts)) + '\n\n')
    for r in results:
        if r[1] != 'pass': f.write('=== %s: %s\n%s\n' % (r[1], r[0], r[2]))
print(dict(counts))
