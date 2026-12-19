# Nasdanika SDK Roadmap

The public roadmap of the [Nasdanika SDK](https://sdk.nasdanika.org): what is planned for the runtime
and its models, as a book and as code.

- **The book:** [roadmap.sdk.nasdanika.org](https://roadmap.sdk.nasdanika.org), also as
  [PDF](https://roadmap.sdk.nasdanika.org/nasdanika-roadmap.pdf) and
  [EPUB](https://roadmap.sdk.nasdanika.org/nasdanika-roadmap.epub), and on
  [Leanpub](https://leanpub.com/nasdanika-sdk-roadmap) as part of the Nasdanika Body of Knowledge.
- **The code:** modules that may graduate to the SDK, with tests that show how to use them, built on
  the released runtime, so everything here can be tried today.
- **The models:** the nano-models that are to join the core model, and the models to migrate.

This is a roadmap and not a release. What is here is a sketch: it builds and its tests pass, and its
names and behavior may change. Nothing is published to Maven Central from this repository.

## What is in it

| Path | What it is | Status |
|---|---|---|
| `runtime/common` | Learners that publish predictors, predictors that answer later, evaluation on waypoints | Sketch |
| `models/core` | Core nano-models: related, change, occupancy, kind, enterprise, document, chart, example | Sketch |
| `models/svg/chart` | Charts written to the runtime's SVG model | Sketch |
| `models/core/sketches`, `models/runtime`, `models/tower`, `models/technology` | Models to migrate, as Xcore files to read | Planned |
| `tests/widgets` | One view rendered four ways, across modules | |
| `book` | The book and the site | |

The book describes each item: why, what it is, how it is used, what is not there yet, and how to help.

Bindings, waypoints, widgets, the terminal, Nasdanika Commander and Nasdanika Explorer have
graduated to the runtime: to its `common`, `widget`, `tui`, `commander` and `explorer` modules.
Their chapters say where they are now and what is still planned for them, and the modules here use
them from there.

## Build

Java 25 and Maven 3.9.

```
mvn verify
```

builds the modules, runs the tests, generates the nano-models from Xcore, and renders the book into
`book/target/book` and the site into `book/target/site`. The runtime comes from Maven Central.

```
mvn verify -Dasciidoctor.skip=true          # everything but the book
mvn -pl models/svg/chart -am package        # one module and what it needs
```

## Nasdanika Commander and Nasdanika Explorer

Two applications for a terminal, which graduated to the runtime in December 2026 and are built
there. The commander is a file manager for wherever the usual one is not installed, and the
explorer is a tree with a view of what is selected in it. In a clone of the
[runtime](https://github.com/Nasdanika-SDK/runtime):

```
mvn -q -pl commander,explorer -am package -DskipTests
java -jar commander/target/commander-VERSION.jar [left directory] [right directory]
java -jar explorer/target/explorer-VERSION.jar
```

In the commander `F3` is view, `F4` edit, `Shift-F4` create, `F5` copy, `F6` move, `F7` new
directory, `F8` delete, `F10` quit, and `F1` shows all the keys. Every command also has a letter,
for terminals that keep function keys for themselves. The runtime's book has a chapter on each
application.

## Taking part

Try it, take a piece, say what is wrong with a design while it is cheap to change, contribute, or
sponsor an item. The chapter "Taking Part" of the book says how, and
[issues](https://github.com/Nasdanika-SDK/roadmap/issues) are the place to start.

If you work with an AI assistant, point it at this repository. `AGENTS.md` tells it how the repository
is laid out, and the chapter "Working with AI Assistants" has requests that work.

## How it is kept

The chapters say what holds now, and the "Revisions" appendix says when and why it came to hold. A
module graduates to the [runtime](https://github.com/Nasdanika-SDK/runtime) by dropping `roadmap` from
its names: `org.nasdanika.sdk.roadmap.runtime.widget` became `org.nasdanika.sdk.runtime.widget`.
Bindings and waypoints have graduated to the runtime's `common` module, widgets and the terminal
to its `widget` and `tui` modules, and the commander and the explorer to its `commander` and
`explorer` modules.

## License

The code and the models are licensed under the [Eclipse Public License 2.0](LICENSE). The text and
figures of the book are licensed under the
[Creative Commons Attribution 4.0 International License](book/LICENSE). Neither license covers the
Nasdanika name or logo.
