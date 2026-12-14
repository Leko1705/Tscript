# Packages: `tscript install`

`tscript install` installs packages into `$TSCRIPT_HOME/packages` (default `~/.tscript/packages`),
the [library root](library_roots.md) of installed packages, like `pip install` does for Python's
`site-packages`. Packages come from the **registry** by name, or from a git repository, a zip archive
of a url or a directory on this machine.

```shell
tscript install                  # installs the [dependencies] of the project here, writes tscript.lock
tscript install colors           # the newest version of the registry; in a project also added to tscript.toml
tscript install colors@1.2       # a version requirement (see below)
tscript install ./mylib          # a project directory or a zip archive on this machine
tscript install https://example.org/shapes-2.0.zip --sha256 <hash>
tscript install git+https://github.com/ada/geometry@v1.0     # a tag (or a commit; --branch <b> for a branch)
tscript install -U colors        # the newest matching version instead of the installed or locked one
tscript uninstall colors
tscript list                     # the installed packages, their versions and sources
```

| Option                | Meaning                                                                                       |
|-----------------------|-----------------------------------------------------------------------------------------------|
| `-U`, `--upgrade`     | takes the newest matching versions (of the given packages, else of all)                       |
| `--no-save`           | only installs: `tscript.toml` and `tscript.lock` of the project are not changed               |
| `--force`             | replaces a package in `packages/` that was copied there by hand                               |
| `--branch <branch>`   | the branch of a git repository                                                                |
| `--sha256 <hash>`     | the expected SHA-256 of an archive of a url                                                   |
| `--registry <url>`    | another registry (default: `TSCRIPT_REGISTRY`, else the registry of Tscript)                  |


## Dependencies in `tscript.toml`

```toml
[dependencies]
colors   = "1.2"                                                     # the registry
geometry = { git = "https://github.com/ada/geometry", tag = "v1.0" } # or rev = "<commit>" / branch = "main"
shapes   = { url = "https://example.org/shapes-2.0.zip", sha256 = "…" }
mylib    = { path = "../mylib" }                                     # compiled with the project
mylib2   = { path = "../mylib2", version = "0.3" }                   # the path, whose version must match
```

A dependency has at most one source (`path`, `git` or `url`); without one it is a package of the
registry. `tag`, `rev` and `branch` need `git`, `sha256` needs `url`. `version` may be given with every
source: the version in the `tscript.toml` of the package must match it.

Dependencies of the registry, git and urls must be installed: `tscript run` reports a missing one or
one whose installed version does not match, with the hint to run `tscript install`. Builtin modules
(e.g. `threading = "*"`) need nothing. A package that was copied into a library root by hand has no
version: it is not checked.

### Versions

A version is `major.minor.patch` (`1.2.0`, also `1.3.0-beta.1`). Requirements are those of Cargo:

| Requirement      | Matches                                         |
|------------------|-------------------------------------------------|
| `"1.2"`, `"^1.2"` | `>=1.2.0, <2.0.0` (the default: compatible updates) |
| `"0.3"`          | `>=0.3.0, <0.4.0` (before 1.0 the minor version counts) |
| `"~1.2"`         | `>=1.2.0, <1.3.0`                               |
| `"=1.2.3"`       | exactly `1.2.3`                                 |
| `">=1.2, <1.5"`  | all comparators (separated by commas) must match |
| `"1.*"`          | `>=1.0.0, <2.0.0`                               |
| `"*"`            | any version                                     |

Pre-releases are only taken if a comparator names a pre-release of the same version
(`">=1.3.0-beta"`). `tscript install colors` saves the requirement `"<major>.<minor>"` of the
installed version (`"1.3"` for 1.3.1).


## Resolution

All packages go into the one folder `packages/`, so there is **one version of each package**. All
requirements of a package (of the project and of other packages) must name the same source and
are matched together; when no version matches all of them, nothing is installed:

```
error: no version of 'strings2' matches 0.3 (by colors), 0.4 (by app); the registry has 0.3.0, 0.4.0
```

Of the matching versions of the registry, `tscript install` takes the one of `tscript.lock`, else
the installed one, else the newest that is not yanked (`-U` skips the first two). A package of git
or a url has the version of its `tscript.toml`. The dependencies of the chosen versions are added,
until nothing changes.

- Packages of the registry can only depend on packages of the registry.
- Installed packages can not depend on paths.
- A package that is installed in a matching version is not downloaded again (no network is needed).

Every package is downloaded, checked (SHA-256, name, version, layout) and staged in
`packages/.tmp` before anything is changed; a failing download changes nothing.

Packages with natives (Java code in jars) are installed with a note, as their code runs with the
rights of the user:
```
installed geometry 1.0.0 from git https://github.com/ada/geometry (tag v1.0)
  note: geometry brings native code (Java), which runs with your rights: geometry/natives/geometry.jar
```

### `tscript.lock`

`tscript install` in a project writes `tscript.lock` next to its `tscript.toml`: the exact versions,
sources, hashes and git commits of all packages it installed. Commit it, so that `tscript install`
installs the same versions on every machine (e.g. for an exercise of a course); a dependency of a
git branch stays at the locked commit until `tscript install -U`.

```toml
version = 1

[[package]]
name = "colors"
version = "1.2.0"
source = "registry+https://raw.githubusercontent.com/Leko1705/tscript-packages/main/"
sha256 = "…"
dependencies = ["strings2"]
```


## What a package is

A package is a project with a `tscript.toml` that has a `name` and (for the registry) a `version`,
and that keeps its modules in `src/<name>/` or in `src/<name>.tscript`, so that installing it adds
exactly one name:

```
colors/                          the project (e.g. a git repository)
  tscript.toml                   [package] name = "colors", version = "1.2.0", natives = ["natives/colors.jar"]
  src/colors/__init__.tscript    import colors;
  src/colors/rgb.tscript         import colors.rgb;
  natives/colors.jar             optional (see writing native functions)
  README.md, tests, ...          not installed
```

It is installed as
```
$TSCRIPT_HOME/packages/
  colors/__init__.tscript
  colors/rgb.tscript
  colors/natives/colors.jar      the jars of 'natives' (a single-file module: colors.jar next to it)
  .installed/colors/
    tscript.toml                 the project file of the package (version, dependencies)
    source.toml                  where it came from (source, sha256, commit)
    files.txt                    the installed files, removed by 'tscript uninstall'
```

`tscript uninstall` only removes packages that `tscript install` installed; packages copied into
`packages/` by hand are left alone (and `tscript install` refuses to replace them without `--force`).


## The registry

The registry is a git repository on GitHub with one file per package, `index/<name>.json`. It only
points to the archives of the packages (e.g. the zip archives of the authors' GitHub releases) and
holds their SHA-256; the code stays with the authors. `tscript install` reads
`<registry>/index/<name>.json` over https.

The registry of Tscript is
[Leko1705/tscript-packages](https://github.com/Leko1705/tscript-packages), read from
`https://raw.githubusercontent.com/Leko1705/tscript-packages/main/`. Another one (e.g. of a course)
is set with `TSCRIPT_REGISTRY` (or `-Dtscript.registry=...`, or `--registry`); a directory on this
machine works too.

```json
{
  "name": "colors",
  "owners": ["ada"],
  "versions": {
    "1.2.0": {
      "url": "https://github.com/ada/tscript-colors/archive/refs/tags/v1.2.0.zip",
      "sha256": "…",
      "dependencies": { "strings2": "0.3" },
      "natives": false
    }
  }
}
```

A version that should no longer be used is marked `"yanked": true`: it is installed only where a
`tscript.lock` names it.

### Publishing a package

1. Tag a release of the package on GitHub (`v1.2.0`), with `version = "1.2.0"` in its `tscript.toml`.
2. Fork the registry, and in the checkout run
   ```shell
   tscript registry add https://github.com/ada/tscript-colors/archive/refs/tags/v1.2.0.zip --owner ada
   ```
   It downloads and checks the archive and writes `index/colors.json` (`--owner`, your GitHub
   account, only for a new package).
3. Commit the file and open a pull request.

Anyone can read the registry, but only pull requests change it. Its workflow runs
`tscript registry check` on every pull request:

- the files are valid and named after their package, which is no builtin module;
- only the owners of a package change it, and the author of a new package is one of its owners;
- published versions are never changed or removed (only `yanked`), files are never deleted;
- a new name is not another one in other letter case or without `_` (`Colors`, `col_ors`);
- the dependencies are packages of the registry with a matching version;
- the archive of every new version matches its SHA-256, is that package and version, has the
  dependencies and natives of the entry, and keeps its modules in `src/<name>/`.

The template of the registry repository, with this workflow, is in
[`distribution/registry`](../distribution/registry).
