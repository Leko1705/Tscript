# Installing Tscript

A Tscript release is one archive per platform: the runtime, the builtin modules (`tdk/`) and a
Java runtime of its own, so users need no Java and no Gradle. The install scripts download the
archive of their platform, check it, unpack it into the Tscript home and put `tscript` on the
`PATH`.

## For users

Linux and macOS:

```shell
curl -fsSL https://github.com/Leko1705/Tscript/releases/latest/download/install.sh | sh
```

Windows (PowerShell):

```powershell
irm https://github.com/Leko1705/Tscript/releases/latest/download/install.ps1 | iex
```

Then open a new terminal and run `tscript --version`, and `tscript run` in a project directory to run it.

Options, for a downloaded script (`sh install.sh --help`):

| install.sh             | install.ps1          |                                                        |
|------------------------|----------------------|--------------------------------------------------------|
| `--version v1.2.0`     | `-Version v1.2.0`    | a release instead of the latest                        |
| `--home <dir>`         | `-Directory <dir>`   | where to install (default: `TSCRIPT_HOME`, else `~/.tscript`) |
| `--archive <file>`     | `-Archive <file>`    | install a downloaded archive (offline)                  |
| `--no-modify-path`     | `-NoModifyPath`      | leave the `PATH` and the shell's startup files alone    |
| `--uninstall`          | `-Uninstall`         | remove Tscript; installed packages are kept             |

With a pipe, options go after `sh -s --`:
`curl -fsSL .../install.sh | sh -s -- --version v1.2.0`.

How `tscript` gets on the `PATH`:

- **Linux/macOS:** if `~/.local/bin` is on the `PATH`, a symlink `~/.local/bin/tscript` is made.
  Otherwise a block marked `# >>> tscript >>>` is added to the startup file of the shell
  (`.zshrc`, `.bashrc` and on macOS `.bash_profile`, fish's `config.fish`, else `.profile`).
- **Windows:** `<home>\bin` is added to the user's `Path` (registry, no administrator needed).

Installing again (a newer release) replaces `bin/`, `runtime/` and `lib/` and keeps
`packages/`; the `PATH` is not changed twice.

## The installation

```
~/.tscript/
  bin/tscript, tscript.bat   launch scripts
  runtime/tscript.jar        the runtime
  runtime/java/              the bundled Java runtime
  lib/                       the builtin modules (tdk/)
  packages/                  installed packages
  VERSION
```

See [library roots](library_roots.md) for how modules are found there.

## Making a release

The workflow `.github/workflows/release.yml` builds the archives on Linux (x64, aarch64), macOS
(x64, aarch64) and Windows (x64), installs each one with the install script and runs a program
with it, then publishes a GitHub release with the archives, their `.sha256` files, `install.sh`
and `install.ps1`. Start it by pushing a version tag:

```shell
git tag v1.0.0
git push origin v1.0.0
```

(or run the workflow by hand under *Actions* and give the tag). The asset names contain no
version (`tscript-linux-x64.tar.gz`), so `releases/latest/download/...` always is the newest.

An archive of the platform you are on can be built locally:

```shell
./gradlew tscriptArchive -PtscriptVersion=v1.0.0   # build/distributions/tscript-<platform>.tar.gz (.zip on Windows) + .sha256
sh distribution/install.sh --archive build/distributions/tscript-linux-x64.tar.gz
```

The scripts download from `https://github.com/Leko1705/Tscript/releases`; set
`TSCRIPT_DOWNLOAD_URL` to another place with the same layout (`<url>/latest/download/<asset>`,
`<url>/download/<version>/<asset>`) to host the archives yourself, e.g. on a website.
