# Maneja la pantalla del EMULADOR con uiautomator. Uso (desde cualquier carpeta):
#   $env:ANDROID_SERIAL="emulator-5554"; $env:PYTHONIOENCODING="utf-8"
#   python tools/emulador/ui.py show | "Texto del botón" | back | type:texto | sleep:2 | clear | shot
# "shot" escribe shot.png en la carpeta actual. Cada argumento es un paso, en orden.
# IMPORTANTE: hay un móvil real conectado al ordenador; sin ANDROID_SERIAL este script se niega a correr.
import os, sys
if not os.environ.get("ANDROID_SERIAL", "").startswith("emulator-"):
    sys.exit("Define ANDROID_SERIAL=emulator-5554: no se toca ningún dispositivo real.")
import os, re, subprocess, sys, time
ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
def adb(*a):
    return subprocess.run([ADB, *a], capture_output=True, timeout=60).stdout.decode("utf-8", "replace")
def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = adb("exec-out", "cat", "/sdcard/ui.xml")
    out = []
    for m in re.finditer(r"<node [^>]*>", xml):
        a = dict(re.findall(r'([a-z-]+)="([^"]*)"', m.group(0)))
        label = a.get("text") or a.get("content-desc")
        if label:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", a["bounds"]))
            out.append((label, (x1 + x2) // 2, (y1 + y2) // 2))
    return out
def show():
    sys.stdout.reconfigure(encoding="utf-8"); print(" | ".join(n[0][:40] for n in nodes()[:40]))
def tap(label, index=0):
    found = [n for n in nodes() if n[0] == label] or [n for n in nodes() if label in n[0]]
    if not found:
        print("NO ENCONTRADO:", label); show(); sys.exit(1)
    adb("shell", "input", "tap", str(found[index][1]), str(found[index][2])); time.sleep(1.2)
for step in sys.argv[1:]:
    if step == "show": show()
    elif step == "back": adb("shell", "input", "keyevent", "4"); time.sleep(1)
    elif step.startswith("type:"): adb("shell", "input", "text", step[5:]); time.sleep(0.8)
    elif step.startswith("sleep:"): time.sleep(float(step[6:]))
    elif step == "clear": adb("shell", "input", "keyevent", "123", *["67"] * 8); time.sleep(0.8)
    elif step == "shot": open("shot.png", "wb").write(subprocess.run([ADB, "exec-out", "screencap", "-p"], capture_output=True).stdout)
    elif step.startswith("last:"): tap(step[5:], -1)
    elif step == "swipe": adb("shell", "input", "swipe", "540", "1800", "540", "600", "300"); time.sleep(1)
    else: tap(step)
