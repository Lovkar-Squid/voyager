"""Render one design with real block textures in a windowless Blender (the driver for mcrender.py).

    python tools/export_all.py endgate3            # writes tools/out/endgate3.b64
    RENDER_NAME=endgate3 MC_JAR=<client assets jar> blender -b --factory-startup --python tools/blender_render.py

Reads tools/out/<RENDER_NAME>.b64 and writes tools/out/shots/<RENDER_NAME><RENDER_SUFFIX>.png. Environment:

    RENDER_NAME    the design, as export_all.py names it (required)
    RENDER_ANGLE   camera angle round the building in degrees (default 45)
    RENDER_PITCH   camera pitch in degrees (default 32)
    RENDER_SUFFIX  appended to the file name, to keep several angles of one design ("-back")
    MC_JAR         the vanilla 1.21.1 client jar or its client-extra assets jar (block textures)
    MC_TEX_DIR     cache folder for the extracted textures (default: the system temp folder)

Tried with Blender 5.1.1: about half a minute for a design of a thousand blocks.
"""
import os

TOOLS = os.path.dirname(os.path.abspath(__file__))
name = os.environ["RENDER_NAME"]
suffix = os.environ.get("RENDER_SUFFIX", "")
kw = {}
if os.environ.get("RENDER_ANGLE"):
    kw["angle_deg"] = float(os.environ["RENDER_ANGLE"])
if os.environ.get("RENDER_PITCH"):
    kw["pitch_deg"] = float(os.environ["RENDER_PITCH"])

ns: dict = {"__name__": "mcrender"}
with open(os.path.join(TOOLS, "mcrender.py"), encoding="utf-8") as f:
    exec(compile(f.read(), "mcrender.py", "exec"), ns)
with open(os.path.join(TOOLS, "out", name + ".b64")) as f:
    payload = f.read()
out = os.path.join(TOOLS, "out", "shots", name + suffix + ".png")
print("RENDER", ns["render_b64"](payload, out, **kw))
