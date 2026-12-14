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
[hotwo/packages.md](https://github.com/Leko1705/Tscript/blob/main/hotwo/packages.md) of Tscript.

`names.json` lists all packages with their newest versions, for the completion of the IDE. Do not
edit it: `.github/workflows/names.yml` writes it (`tscript registry names`) after every merge.

## Maintaining the registry

- **Ruleset of `main`** (Settings, Rules): target the default branch; restrict deletions, block
  force pushes, require a pull request (0 approvals for automatic merges), and require the status
  check `check` (it can be added once it has run). Bypass: only deploy keys (see below).
- **Deploy key for `names.json`**: the workflow `names` pushes `names.json` to `main` after every
  merge. Make a key pair (`ssh-keygen -t ed25519 -N "" -f names_key`), add `names_key.pub` under
  Deploy keys with write access, add the private key `names_key` as the Actions secret
  `NAMES_DEPLOY_KEY`, add *Deploy keys* to the bypass list of the ruleset, and delete both files.
- **Contributors' first pull requests**: GitHub asks a maintainer to approve the workflow run of a
  pull request from someone who has not contributed before (*Approve and run* on the pull request);
  until then it is neither checked nor merged.
- **Automatic merges** (`.github/workflows/merge.yml`, after the check passed): the repository variable `AUTO_MERGE` (Settings, Secrets and variables,
  Actions, Variables):
  - not set: a maintainer reviews and merges every pull request;
  - `versions`: new versions and yanks of packages that are in the registry already are merged when
    the check passes; new packages, changed owners and natives (Java code) that a package did not
    have before wait for a maintainer;
  - `true`: every pull request that passes the check is merged.

  The check proves that a version is what its entry says (owners, hash, name, layout) and that
  published versions never change, but not that its code is harmless: Tscript code can use files,
  programs and the network, and natives are Java code. Review new packages; a package that turns out
  to be malicious is yanked (`"yanked": true`) and no longer installed.
