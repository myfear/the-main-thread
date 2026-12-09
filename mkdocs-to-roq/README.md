# TechXchange LAB-1113 with Quarkus Roq

This Maven project builds the complete guide for **Modern Java Development Workflow: Quarkus, Containers, and IBM Bob** as a static website. It includes the seven exercises, troubleshooting guide, screenshots and downloads from [the original MkDocs workshop](https://github.com/myfear/techxchange-2026-quarkus-bob-lab-1113/tree/48f752d87786427eff8365b614d40d82ab7e18a8).

To follow the migration with a site of your own, read [How to migrate a MkDocs site to Quarkus Roq](https://www.the-main-thread.com/p/migrate-mkdocs-to-quarkus-roq).

## Read and edit the guide locally

Install a JDK 25 distribution with `java` on your path. Run the commands below from the directory containing this README and `pom.xml`. The Maven wrapper downloads Maven and the site dependencies on first use. On Windows use `mvnw.cmd`.

```sh
./mvnw quarkus:dev
```

Open the [workshop](http://localhost:8080/) in a browser. Edit a sentence in `content/exercises/environment.md`, save it, and refresh the exercise. Follow **Maven not found (SDKMAN)** inside its checkpoint. The browser should open the matching heading on the troubleshooting page.

The JDK and wrapper are enough to build the guide. IBM Bob, Podman and the other tools listed in the workshop are for participants doing the exercises.

## Generate and check the static site

Stop dev mode with Ctrl+C. Generate the site and run the Java integration tests.

```sh
./mvnw verify
jwebserver -b 127.0.0.1 -p 8000 -d "$PWD/target/roq"
```

Open the [generated site](http://localhost:8000/). Search for `Maven not found`, open the troubleshooting result, and use **Downloads** to save the workspace instructions as `AGENTS.md`. The server is the simple static file server included in the JDK. The integration tests check the HTML, heading targets, code blocks, local assets, downloads, search index and sitemap.

## Host under a repository path

Set `SITE_URL` to the destination origin and `QUARKUS_HTTP_ROOT_PATH` to the path where the site will be mounted. For example, for `https://example.github.io/my-workshop/`, build with:

```sh
SITE_URL=https://example.github.io QUARKUS_HTTP_ROOT_PATH=/my-workshop ./mvnw verify
```

Publish the **contents** of `target/roq/` at that path. When you copy this companion to its own repository root, the included [Pages workflow](.github/workflows/pages.yml) reads the origin and path from GitHub, verifies the site and uploads the generated directory. Select **GitHub Actions** as the publishing source in the repository’s Pages settings. Keep the origin free of the repository path so it appears only once in search results and the sitemap. For a local preview on a different port, generate the files with the matching `SITE_URL`.

## Where to make changes

- Edit the lessons in `content/` and keep their order in `data/menu.yml`.
- Use `templates/` for shared layout and `web/` for the workshop’s styles and browser interactions.
- Keep downloads and shared images in `public/` at the paths readers use.
- Set generator options in `src/main/resources/application.properties`. The Roq site and the application participants create in the lab have separate Quarkus versions.

Markus Eisele and Alex Soto authored the original workshop guide. The educational material carries IBM’s copyright and the [Apache License, Version 2.0](LICENSE). The PDF and slides are the original downloads, so links already embedded in them point to the original workshop site.
