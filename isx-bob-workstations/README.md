# IBM Bob in disposable ISX workstations

Give two Bob Shell sessions copies of the same Java application, then fetch their commits for review on your Mac. The [walkthrough on The Main Thread](https://www.the-main-thread.com/p/ibm-bob-isx-workstations) explains how ISX separates each task from the host checkout.

The starting application uses Quarkus 3.39.1 and JDK 25. `GET /catalog` lists three products. `GET /shipping/quote` returns `{"service":"standard","price":12}`. The [catalog prompt](lab/prompts/catalog-search.md) and [shipping prompt](lab/prompts/express-shipping.md) describe the two features Bob will add.

## Set up the Mac

Use an Apple Silicon Mac with macOS 15 or later, Homebrew, Git with a commit identity, and a JDK 25 for local verification. These instructions target ISX 0.6.7 and Bob Shell 2.2.0. ISX installs Bob in the guests, so the version can change with a new template build.

From a fresh clone, start in `isx-bob-workstations`. If you already have ISX, upgrade the formula and check `isx doctor` before rebuilding. For a first installation, run

```bash
brew install Sanne/tap/incus-spawn
isx init
```

Select Bob, configure your IBM Bob inference credential and review the IBM license terms. You can skip GitHub, sharing your Git identity and opening the example agent. The lab runner supplies its own commit identity. Keep the VM and proxy running. If you declined login services, run `isx vm start` and then `isx proxy start` in a separate terminal.

If you used the earlier template, leave out its manual Bob environment override. ISX supplies an instance-specific [credential proof](https://isx.run/docs/credential-proofs) in the guest login environment. Treat the proof as sensitive. The guest can make billable requests through the proxy.

## Create a standalone repository

Start with an unused `~/bob-lab` directory name. Stop if the directory exists. Run these commands from the companion directory in the Git clone.

```bash
mkdir ~/bob-lab
git archive HEAD lab | tar -x -C ~/bob-lab --strip-components=1
git -C ~/bob-lab init -b main
git -C ~/bob-lab add .
git -C ~/bob-lab commit -m 'Start the Bob lab'
```

The archive contains just the committed files in `lab/`. For a project with its own Git repository, you can skip this step and change `host-source` to point to a complete local checkout. ISX exports **all local branches and tags with their reachable history**, including unpushed commits. Uncommitted edits stay on the host. Review what the agent will receive before building.

## Build and branch the template

Review [bob-lab.yaml](bob-lab.yaml). The [host-source setting](https://github.com/Sanne/incus-spawn/blob/v0.6.7/docs/TEMPLATES.md#host-sources) requires a trusted template. Install it in your personal ISX images directory. If the file exists, check it before replacing it.

```bash
isx validate bob-lab.yaml
mkdir -p ~/.config/incus-spawn/images
cp -i bob-lab.yaml ~/.config/incus-spawn/images/
isx build tpl-bob-lab --yes
```

The host access warning identifies `~/bob-lab`. The build installs Fedora's OpenJDK 25 and uses the project's Maven wrapper to run the two baseline tests. A successful build ends with `tpl-bob-lab built`. A warning about the missing Git identity is expected if you skipped identity setup.

```bash
isx branch mt-catalog --from tpl-bob-lab --cpu 2 --memory 4GB --format=plain
isx branch mt-shipping --from tpl-bob-lab --cpu 2 --memory 4GB --format=plain
git -C ~/bob-lab remote -v
isx exec mt-catalog -- bob --version
```

Both instances start in `/home/agentuser/bob-lab`. Each gets a copy of the repository and the populated Maven cache. Look for an `isx://` remote for each instance in the host repository. The two containers share the appliance kernel.

## Run the two tasks

Run the commands in separate terminals to let both sessions proceed at once.

```bash
isx exec mt-catalog -- bash scripts/run-task.sh catalog
```

```bash
isx exec mt-shipping -- bash scripts/run-task.sh shipping
```

[Non-interactive Bob sessions](https://bob.ibm.com/docs/shell/getting-started/start-bobshell-non-interactive) pre-approve tools. The [guest runner](lab/scripts/run-task.sh) limits each session to 20 turns and one Bobcoin, disables MCP and subagents, repeats the tests, checks staged whitespace and commits on a feature branch. Check that each command exits successfully and prints a commit. For a failure, inspect the guest with `isx shell mt-catalog` or `isx shell mt-shipping` before retrying in a fresh branch of the template.

## Review and test the commits

Keep both instances running. Fetch into local branches so each result survives removal of its ISX remote.

```bash
cd ~/bob-lab
git fetch mt-catalog feature/catalog-search:review/catalog
git fetch mt-shipping feature/express-shipping:review/shipping
git log --oneline main..review/catalog
git diff main review/catalog
git log --oneline main..review/shipping
git diff main review/shipping
```

Expect one commit per task, limited to its resource and test. Check for case-insensitive matches on both product name and SKU, and for all three products on a blank query. Express shipping should cost 24, standard shipping 12, and an unknown speed should return HTTP 400. Review the code before executing it on the host.

To accept both reviewed commits, start a separate branch from the baseline.

```bash
git switch -c combined main
git cherry-pick review/catalog review/shipping
./mvnw -B verify -DskipITs=false
java -jar target/quarkus-app/quarkus-run.jar
```

The same verification and launch commands run the original application from the companion's `lab/` directory. With the combined application running, try these requests in another terminal.

```bash
curl 'http://localhost:8080/catalog?q=ROBot'
curl 'http://localhost:8080/catalog?q=U-2'
curl 'http://localhost:8080/shipping/quote?speed=express'
curl -i 'http://localhost:8080/shipping/quote?speed=overnight'
```

Expect just Robot arm, just Conveyor belt, an express quote for 24 and HTTP 400, respectively. Stop the application with Ctrl+C.

## Remove the instances

After fetching the commits you want to keep, run

```bash
isx destroy mt-catalog
isx destroy mt-shipping
git -C ~/bob-lab branch
```

Confirm each removal. ISX removes the two remotes. The local branches and stopped template survive. Branch the template again for the original snapshot. To use newer code, check out the desired commit on a branch in `~/bob-lab` and rebuild the template. The host VM, proxy and account configuration have a separate [lifecycle](https://isx.run/docs/cli).
