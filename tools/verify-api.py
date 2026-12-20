"""Check the upstream plugin's public and protected binary API (JDK javap)."""
import re
import sys
import subprocess
import zipfile

old, new = sys.argv[1:]
def surface(path):
    with zipfile.ZipFile(path) as jar:
        classes = [item[:-6].replace('/', '.') for item in jar.namelist()
                   if item.startswith('org/black_ixx/playerpoints/') and '/libs/' not in item
                   and item.endswith('.class') and '$' not in item]
    output = subprocess.check_output(['javap', '-classpath', path, '-protected', '-s', *classes], text=True)
    symbols = set()
    for line in output.splitlines():
        if line.endswith('{'):
            owner = re.search(r'(?:class|interface|enum) ([^ <]+)', line)[1]
            symbols.add((owner,'',''))
        elif line.startswith(('  public ', '  protected ')):
            member = line.split('(')[0].split()[-1]
        elif 'descriptor:' in line:
            symbols.add((owner,member,line.strip()))
    return symbols

original = surface(old)
missing = original - surface(new)
if missing:
    raise SystemExit('Missing symbols: '+str(sorted(missing)))
print('All',len(original),'upstream classes and member descriptors retained')
