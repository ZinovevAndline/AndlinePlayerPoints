"""Rebuild ANDLINE sources using the verified, relocated upstream dependencies.
Requires a JDK 21 and PP_CP (the Bukkit API and optional integrations on the compiler classpath).
"""
import hashlib, os, re, subprocess, tempfile, urllib.request, zipfile
from pathlib import Path

version = re.search("(?m)^version = '([^']+)'", Path("build.gradle").read_text())[1]
base = Path(os.getenv("PP_BASE", "build/PlayerPoints-3.3.0.jar"))
if not base.exists():
    base.parent.mkdir(parents=True, exist_ok=True)
    urllib.request.urlretrieve("https://cdn.modrinth.com/data/bPX4jcVd/versions/kdq9YZjk/PlayerPoints-3.3.0.jar", base)
if hashlib.sha512(base.read_bytes()).hexdigest() != (
    "8e1c29c7c1eb273cfe56ca84e2cb4747c33e3e57a6f54bfc2b87760ae6ee0c29"
    "c3987479d17115f02a10bbc4e1bb53d357b5268b2ec3def9bcd0b74a94b0965c"):
    raise SystemExit("Incorrect upstream 3.3.0 checksum")
out = Path("build/libs") / ("AndlinePlayerPoints-" + version + ".jar")
out.parent.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory() as tmp:
    temp = Path(tmp)
    classes = temp / "classes"
    classes.mkdir()
    sources, replaced = [], set()
    for path in Path("src/main/java").rglob("*.java"):
        name = path.relative_to("src/main/java")
        original = subprocess.run(["git","show","c88162a69d98ee8714fd85a61c0d51faa6c74e2c:" + str(path)],
                                  stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        if original.returncode == 0 and original.stdout == path.read_bytes():
            continue
        dest = temp / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(path.read_text().replace("dev.rosewood.rosegarden", "org.black_ixx.playerpoints.libs.rosegarden"))
        sources.append(str(dest))
        replaced.add(name.with_suffix("").as_posix())
    subprocess.run(["javac","--release","8","-parameters","-proc:none","-encoding","UTF-8","-d",str(classes),
                    "-cp",str(base)+os.pathsep+os.environ["PP_CP"], *sources],check=True)
    resources = Path("src/main/resources")
    with zipfile.ZipFile(base) as old, zipfile.ZipFile(out,"w",compression=zipfile.ZIP_DEFLATED) as jar:
        for info in old.infolist():
            name = info.filename
            if name.endswith(".class") and name[:-6].split("$")[0] in replaced: continue
            if (resources / name).is_file() or name == "LICENSE": continue
            jar.writestr(info, old.read(info))
        for path in classes.rglob("*.class"):
            jar.write(path, path.relative_to(classes))
        for path in resources.rglob("*"):
            if path.is_file():
                jar.writestr(path.relative_to(resources).as_posix(), path.read_bytes().replace(b"@version@",version.encode()))
        jar.write("LICENSE")
print(out)
