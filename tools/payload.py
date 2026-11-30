"""Write one design's render payload (zlib+base64 JSON) to tools/out/payload_<name>.txt.

    python tools/payload.py wizardtower3
"""
import sys, zlib, base64
from designs import launchpad, endgate, wizardtower
import paths

LOOKS = {'launchpad': launchpad, 'endgate': endgate, 'wizardtower': wizardtower}

name = sys.argv[1]
look, level = name[:-1], name[-1:]
if look not in LOOKS or level not in "12345" or not level:
    sys.exit(f"unknown design {name!r}: expected one of {', '.join(LOOKS)} followed by a level 1-5")
s = LOOKS[look](int(level))
payload = base64.b64encode(zlib.compress(s.to_render_json().encode(), 9)).decode()
open(paths.out(f'payload_{name}.txt'), 'w').write(payload)
print(name, len(payload))
