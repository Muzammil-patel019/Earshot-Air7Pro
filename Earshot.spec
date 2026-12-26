import sys

from PyInstaller.utils.hooks import collect_submodules

sys.path.insert(0, SPECPATH)
from version_resource import version_resource

# Live editing runs code this build has never seen, so bundle the whole standard library
# and every module of the packages the app uses.
SKIP = {"ensurepip", "idlelib", "test", "tkinter", "turtle", "turtledemo", "venv"}
SKIP |= {"antigravity", "this"}  # Python's own jokes: importing them opens a web page or prints
modules = ["clr"]
for name in sorted(sys.stdlib_module_names - SKIP):
    modules += [name] if name.startswith("_") else [name, *collect_submodules(name)]
for name in ("PIL", "pystray", "serial"):
    modules += collect_submodules(name)

icons = ["app_icon.ico"]
icons += [f"icon_{name}.png" for name in ("anc", "transparency", "normal", "disconnected")]

a = Analysis(
    ["launcher.py"],
    datas=[("ui/web", "ui/web"), *((icon, ".") for icon in icons)],
    hiddenimports=modules,
)
exe = EXE(
    PYZ(a.pure),
    a.scripts,
    a.binaries,
    a.datas,
    name="Earshot",
    console=False,
    upx=False,
    icon="app_icon.ico",
    version=version_resource("Earshot"),
)
