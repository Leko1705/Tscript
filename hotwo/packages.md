# Packages: `tscript install`

`tscript install` installs the packages of a project into the project itself, into
`.tscript/packages` next to its `tscript.toml`, like `uv` does with the `.venv` of a Python project.
Each project has its own versions, and a project only sees the packages it declares. Downloads are
kept in a global cache (`$TSCRIPT_HOME/cache`), so a package is downloaded once for all projects.
Outside a project (or with `-g`) packages go into `$TSCRIPT_HOME/packages` (default
`~/.tscript/packages`), the global [library root](library_roots.md), as `pip install` does for
`site-packages`. Packages come from the **registry** by name, or from a git repository, a zip
archive of a url or a directory on this machine.

```shell
tscript install                  # installs the [dependencies] of the project into .tscript/packages, writes tscript.lock
tscript install colors           # the newest version of the registry; in a project also added to tscript.toml
tscript install colors@1.2       # a version requirement (see below)
tscript install ./mylib          # a project directory or a zip archive on this machine
tscript install https://example.org/shapes-2.0.zip --sha256 <hash>
tscript install git+https://github.com/ada/geometry@v1.0     # a tag (or a commit; --branch <b> for a branch)
tscript install -U colors        # the newest matching version instead of the installed or locked one
tscript install -g colors        # into $TSCRIPT_HOME/packages, for all programs
tscript uninstall colors         # in a project: removes it from tscript.toml and from .tscript/packages
tscript list                     # the installed packages, their versions and sources (-g: the global ones)
tscript cache                    # where the cache is and how big it is; 'tscript cache clean' empties it
```

| Option                | Meaning                                                                                       |
|-----------------------|-----------------------------------------------------------------------------------------------|
| `-U`, `--upgrade`     | takes the newest matching versions (of the given packages, else of all)                       |
| `-g`, `--global`      | installs into `$TSCRIPT_HOME/packages`: `tscript.toml` and `tscript.lock` are not changed     |
| `--offline`           | takes the packages from the cache, without network (fails if one is not there)                |
| `--force`             | replaces a package in `packages/` that was copied there by hand                               |
| `--branch <branch>`   | the branch of a git repository                                                                |
| `--sha256 <hash>`     | the expected SHA-256 of an archive of a url                                                   |
| `--registry <url>`    | another registry (default: `TSCRIPT_REGISTRY`, else the registry of Tscript)                  |


## Per project, with a global cache

```
app/
  tscript.toml
  tscript.lock                    commit it
  .tscript/                       not committed (it has its own .gitignore)
    packages/                     the packages of app, in the layout of a library root (see below)
$TSCRIPT_HOME/cache/
  archives/<sha256>/              the unpacked archives of the registry and of urls, by their SHA-256
  git/<repository>/<commit>/      the checkouts of git repositories, by their commit
```

`tscript install` in a project makes `.tscript/packages` exactly what the project needs: it installs
what is missing and removes the packages that are no longer required (`removed colors (no longer
required)`). Two projects can use two versions of the same package. A package whose archive (by its
SHA-256 of the registry or of `tscript.lock`) or git commit is in the cache is copied from there,
without network; `--offline` never uses the network.

The project sees, in this order, the builtins of `$TSCRIPT_HOME/lib`, its own packages, the global
packages of `$TSCRIPT_HOME/packages` and `TSCRIPT_PATH` (see [library roots](library_roots.md)).

### `tscript run` installs what is missing

Like `uv run`, `tscript run` (of a project) first brings `.tscript/packages` up to date with
`tscript.toml` and `tscript.lock`, quietly: after a `git clone` (or a changed `tscript.toml`),
`tscript run` is enough. Only packages that are missing or do not match are installed; a run with
everything installed needs no network.

| Option        | Meaning                                                                 |
|---------------|-------------------------------------------------------------------------|
| `--no-sync`   | runs without installing (a missing package is then an error)            |
| `--offline`   | installs only from the cache                                            |

So `tscript install` is not required in a project; it is the command that adds a package
(`tscript install colors`), upgrades (`-U`) and shows what is installed.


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

Dependencies of the registry, git and urls must be installed: `tscript run` installs them (unless
`--no-sync`), and the IDE (and `tscript run --no-sync`) reports a missing one or one whose installed version
does not match, with the hint to run `tscript install`. Builtin modules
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

All packages of a project go into the one folder `.tscript/packages`, so there is **one version of
each package** in a project. All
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

Every package is downloaded (or taken from the cache), checked (SHA-256, name, version, layout) and
staged in `packages/.tmp` before anything is changed; a failing download changes nothing.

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
.tscript/packages/               (or $TSCRIPT_HOME/packages/ with -g)
  colors/__init__.tscript
  colors/rgb.tscript
  colors/natives/colors.jar      the jars of 'natives' (a single-file module: colors.jar next to it)
  .installed/colors/
    tscript.toml                 the project file of the package (version, dependencies)
    source.toml                  where it came from (source, sha256, commit)
    files.txt                    the installed files, removed by 'tscript uninstall'
```

`tscript uninstall -g` only removes packages that `tscript install` installed; packages copied into
`packages/` by hand are left alone (and `tscript install` refuses to replace them without `--force`).
In a project, `tscript uninstall colors` removes `colors` from `[dependencies]` and then installs
the project again, which removes `colors` (and the packages only it needed).


## The registry

The registry is a git repository on GitHub with one file per package, `index/<name>.json`. It only
points to the archives of the packages (e.g. the zip archives of the authors' GitHub releases) and
holds their SHA-256; the code stays with the authors. `tscript install` reads
`<registry>/index/<name>.json` over https. `names.json` lists all packages with their newest
version, for the completion of the IDE; a workflow of the registry writes it after every merge
(`tscript registry names`).

The registry of Tscript is
[Leko1705/tscript-packages](https://github.com/Leko1705/tscript-packages), read from
`https://raw.githubusercontent.com/Leko1705/tscript-packages/main/`. All its packages can be browsed
in [its `index` folder](https://github.com/Leko1705/tscript-packages/tree/main/index); the
`tscript.toml` of a new project (`tscript init`, the project wizard of the IDE) points there, above
`[dependencies]`. Another one (e.g. of a course)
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

Pull requests that pass are merged by a maintainer, or automatically, as the variable `AUTO_MERGE`
of the registry repository says: `versions` merges new versions of packages that are in the registry
already (same owners, no new natives) and leaves new packages for review; `true` merges everything
that passes. The check proves what a package is, not that its code is harmless, so new packages are
reviewed; a malicious one is yanked.

The template of the registry repository, with this workflow, is in
[`distribution/registry`](../distribution/registry).


## In the IDE

The IntelliJ plugin knows the packages of the registry, as PyCharm knows PyPI and RustRover
knows crates.io. It reads `names.json` and the files of the packages in the background (again
after 30 minutes) and works on in the meantime and without network.

- **Completion** in `[dependencies]`: the packages of the project's library roots, the builtin
  modules and the packages of the registry; `colors` completes to `colors = "1.2"` (its newest
  version). In a version string, the versions of the registry (newest first), the installed version
  and `"*"`.
- **Errors** (red): a package that the registry does not have (and no library root either), and a
  requirement that no version of the registry matches (`no version of 'colors' matches "3"; the
  registry has 1.0.0, 1.2.0`). Without network nothing is reported as missing.
- **Warnings**: a dependency that is not installed (or not in a matching version), with the quick fix
  *Install the packages of the project (tscript install)* (Alt+Enter), and a weak warning when the
  registry has a newer version than the requirement allows.
- **Imports**: `import shapes;` that is not found, but is a package of the registry, has the quick fix
  *Add 'shapes = "2.1"' to tscript.toml and install it*. An import of a dependency of
  `tscript.toml` that is not installed has the quick fix *Install the packages of the project*.
- **Undeclared packages** (warning): an import of a package that `tscript install` installed (e.g.
  globally with `-g`), but that `[dependencies]` does not name. It works on this machine, but not on
  another one. The quick fix adds it with its installed version (or its git repository or url) and
  installs it. Builtin modules, packages copied by hand and `TSCRIPT_PATH` are not reported.
- `.tscript/packages` is a library of the project (*Tscript Packages*): imports of its packages
  resolve, complete and navigate, and the folder is excluded from the project's own files.
