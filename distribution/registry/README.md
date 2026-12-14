# The Tscript package registry

The packages that `tscript install <name>` installs. Each package is one file, `index/<name>.json`:
its owners (GitHub accounts) and its versions, each with the address of its zip archive and the
archive's SHA-256. The code of the packages stays with their authors.

```shell
tscript install colors        # installs the newest version of index/colors.json
```

## Publishing a package

1. Give your project a `tscript.toml` with `name` and `version`, keep its modules in
   `src/<name>/` (or `src/<name>.tscript`), and tag a release on GitHub (`v1.2.0`).
2. Fork this repository and run, in your checkout:
   ```shell
   tscript registry add https://github.com/<you>/<repo>/archive/refs/tags/v1.2.0.zip --owner <you>
   ```
   (`--owner` only for a new package.) It checks the archive and writes `index/<name>.json`.
3. Commit the file and open a pull request.

Every pull request is checked by `tscript registry check` (see `.github/workflows/check.yml`):
only the owners change a package, published versions are never changed or removed (set
`"yanked": true` instead), and every new version must match its archive. The full rules are in
[hotwo/packages.md](https://github.com/Leko1705/Tscript/blob/master/hotwo/packages.md) of Tscript.

`names.json` lists all packages with their newest versions, for the completion of the IDE. Do not
edit it: `.github/workflows/names.yml` writes it (`tscript registry names`) after every merge.

## Maintaining the registry

- Protect the branch `main`: changes only by pull requests, with the check `check` required.
- Set the repository variable `AUTO_MERGE` to `true` to merge pull requests that pass the check
  without review; until then a maintainer reviews and merges them. Reviewing at least the first
  version of a package with natives (`"natives": true`) is recommended: it is Java code.
