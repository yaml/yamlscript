YS / YAMLScript
===============

Program in YAML — Code is Data


## About YS / YAMLScript

**YS** (aka **[YAMLScript](https://yamlscript.org)**) is a YAML loader (with
**Functional Programming Capabilities**) for 32 (and counting) programming
languages:

**[Ada](https://alire.ada.dev/crates/yamlscript.html)**,
**[C#](https://www.nuget.org/packages/YAMLScript/)**,
**[Clojure](https://clojars.org/org.yamlscript/clj-yamlscript)**,
**[Crystal](https://shardbox.org/shards/yamlscript)**,
**[D](https://code.dlang.org/packages/yamlscript)**,
**[Dart](https://pub.dev/packages/yamlscript)**,
**[Delphi (Free Pascal)](https://github.com/yaml/yamlscript-delphi)**,
**[Dyalog APL](https://github.com/yaml/yamlscript/tree/main/dyalog)**,
**[Elixir](https://hex.pm/packages/yamlscript)**,
**[Erlang](https://github.com/yaml/yamlscript/tree/main/erlang)**,
**[F#](https://github.com/yaml/yamlscript/tree/main/fsharp)**,
**[Fortran](https://github.com/yaml/yamlscript-fortran)**,
**[Go](https://github.com/yaml/yamlscript-go)**,
**[Haskell](https://hackage.haskell.org/package/yamlscript)**,
**[Java](https://clojars.org/org.yamlscript/yamlscript)**,
**[Julia](https://juliahub.com/ui/Packages/General/YAMLScript)**,
**[Kotlin](https://clojars.org/org.yamlscript/kotlin-yamlscript)**,
**[Lua](https://luarocks.org/modules/ingy/yamlscript)**,
**[MoonBit](https://mooncakes.io/docs/ingydotnet/yamlscript)**,
**[Nim](https://github.com/yaml/yamlscript-nim)**,
**[NodeJS](https://www.npmjs.com/package/@yaml/yamlscript)**,
**[Perl](https://metacpan.org/pod/YAMLScript)**,
**[PHP](https://packagist.org/packages/yaml/yamlscript)**,
**[PowerShell](https://github.com/yaml/yamlscript/tree/main/powershell)**,
**[Python](https://pypi.org/project/yamlscript/)**,
**[R](https://github.com/yaml/yamlscript-r)**,
**[Raku](https://raku.land/zef:ingy/YAMLScript)**,
**[Ruby](https://rubygems.org/gems/yamlscript)**,
**[Rust](https://crates.io/crates/yamlscript)**,
**[Scala](https://github.com/yaml/yamlscript/tree/main/scala)**,
**[Swift](https://github.com/yaml/yamlscript-swift)** and
**[Zig](https://github.com/yaml/yamlscript-zig)**.

Try using YS in place of your current YAML loader!

* It's as easy to use as your current YAML loader
  * Loads your existing YAML files properly
* It works the same way in every programming language
  * Same API, same features, same bugs, same bug fixes
* YS has optional functional programming features
  * File imports, string interpolation, standard library, etc
  * Everything a compiled programming language has

How can YS offer all this?

**YS is also a functional programming language!**

Like [PyYAML](https://pyyaml.org/) and many other YAML loaders, YS is
implemented to the [YAML 1.2 specification](https://yaml.org/spec/1.2.2/).
But instead of loading YAML into directly into its intended data structure, a YS
loader loads YAML into a Lisp AST (abstract syntax tree) data structure.
The AST is then rendered into Lisp code and evaluated by a full-featured
runtime, resulting in the intended data structure.

The specific Lisp is [Clojure](https://clojure.org/), which is very capable,
mature and well-documented programming language with a large ecosystem of
libraries and tools.

> Note: You may be aware that Clojure is a JVM hosted language (and also a
> JavaScript hosted one via ClojureScript), but YS doesn't need either of those.
> YS is compiled to a native binary executable and also a native shared library.
> The shared library can be used by nearly any programming language, including
> the ones listed above.

Not only can you use YS as a loader library from a programming language, but you
can also use it from the command line with the `ys` command.

YS is awesome for:

* Querying, manipulating and transforming YAML (and JSON) files
  * Outputs include YAML, JSON, CSV, TSV and EDN
* Refactoring large monolithic YAML files into smaller, more manageable files
* Using data from external sources in your YAML files
  * Files, web, databases, APIs, shell commands, etc
* Applying over 1000 built-in functions to your YAML data
* Using YS libraries for even more functionality
* Writing complete programs, applications, automation scripts

**YS is an official language on the
[Exercism](https://exercism.org/tracks) (free) language learning site!**  
It's a great way to learn how to program in YS.


## A Quick Example

First you'll need to install `ys` and/or `libys`.
You can install them both persistently with this single command:
```bash
source <(curl -sL https://in-1.cc) --local ys libys
```

> See [Installing YS](https://yamlscript.org/doc/install/) for full details.

Now say you have a file called `file.yaml` that looks like this:
```yaml
name: Fido
age: 6
dog years: 42
likes: [running, fetching, playing, treats]
```

You can load it with:
```bash
ys --json file.yaml
```

And get this output:
```json
{"name":"Fido",
 "age":6,
 "dog years":42,
 "likes":["fetching", "playing", "running", "treats"]}
```

Nothing special here.
YS is 100% compatible with existing YAML files, so this is just what you'd
expect.

But here's where it gets interesting...
Let's say you want to add some dynamic logic:

```yaml
!ys-0:
age =: 6

name: Fido
age:: age
dog years:: age * 7
likes::
  sort:: [running, fetching, playing, treats]
```

The first line is a special tag that tells YS that this file may contain code.
The `age =: 6` sets a variable, and the `::` tells YS that the value is a code
expression, not a data value.
We've also used the standard `sort` function to sort the `likes` list.

Let's load it via a Python using the `yamlscript.py` module this time:
```bash
python3 -c '
import json, yamlscript;
print(json.dumps(yamlscript.YAMLScript()
                 .load(open("file.yaml").read())))' 
{"name": "Fido", "age": 6, "dog years": 42,
 "likes": ["fetching", "playing", "running", "treats"]}
```

The good stuff is all sorted and the dog years are calculated automatically!


## Real-World Examples

Want to merge multiple YAML files with environment variable overrides?

```yaml
!ys-0:
config =:
  merge:
    load: 'base-config.yaml'
    load: 'prod-config.yaml'

database:
  host:: config.database.host
  port:: config.database.port || 5432
  ssl:: ENV.environment == 'production'
```

Need to transform data from an API?

```yaml
!ys-0:
users =: http/get('https://api.example.com/users'):json/load

active-users::
  map user-data:
    filter users:
      fn(u):
        (u.status == 'active') &&
        (u.lastLogin > date('-30d'))

defn user-data(u)::
  name:: "$(u.firstName) $(u.lastName)"
  email:: u.email
  role:: u.role:uc
```

<!--
Want to generate Kubernetes manifests dynamically?

```yaml
!ys-0:
apps =: ['web', 'api', 'worker']
replicas =: ENV.PRODUCTION ? 3 : 1

deployments::
  apps:map(fn [app] =>
    apiVersion: 'apps/v1'
    kind: 'Deployment'
    metadata:
      name: app
      labels:
        app: app
    spec:
      replicas: replicas
      selector:
        matchLabels:
          app: app
      template:
        spec:
          containers:
          - name: app
            image: "mycompany/$app:$ENV.VERSION"
            resources:
              limits:
                memory: ENV."${app:upper-case()}_MEMORY" || '512Mi'
                cpu: ENV."${app:upper-case()}_CPU" || '500m')
```
-->


## Getting Started with YS

There are two primary ways to use YS:

* Using the `ys` command line runner / loader / compiler / installer
* Using a YAMLScript library in your own programming language

The `ys` command line tool is the easiest way to get started with YS.
You can use it to load / evaluate / transform YAML files and print the result as
YAML, JSON, CSV, TSV, or EDN.
Or you can use it to run programs written in YS.

You can also use YS as a library in your own programming language.
For example, in Python you can use the `yamlscript` module like this:

```python
from yamlscript import YAMLScript
ys = YAMLScript()
text = open("foo.yaml").read()
data = ys.load(text)
```


### Supported Operating Systems

YS is supported on these operating systems:

* Linux
* macOS
* FreeBSD
* Windows

Release executables are available for these platform and architecture pairs:

* Linux, macOS, and Windows on `x86_64` and `aarch64`
* FreeBSD on `x86_64`
* WASI Preview 1 on WebAssembly

The native `ys` executable and `libys` shared library use Gloat and Glojure and
do not require Java or a JVM.
The WASI release contains the `ys` executable only.

### Building the native runtime

The native builds pin Gloat, Glojure, and the `ys-v0-glj` source revision in
`common/glojure.mk`.
They fetch the inputs into `.cache/` and regenerate the runtime from this
checkout's `core/lib` before compiling either `ys` or `libys`.
This automatically includes the version bump performed by `make release` and
does not require publishing the new `ys.v0` JAR before building the release.

```bash
make -C cli build
make -C libys build
make -C cli glojure-build-info
make -C cli test-glojure-build-inputs
```

The runtime cache includes its source revision, YAMLScript version, and
Glojure version.
Changes to the standard-library sources also trigger regeneration.
Release CI must be able to fetch the pinned runtime commit from its public
repository.
For local testing of a commit that is not available there yet, pass an
explicit fetch URL with `YS-V0-GLJ-REPO=/path/to/ys-v0-glj`.
The build still checks out the pinned commit rather than using that working
tree's files.


## Usage Examples in Your Language

Here's some examples of how to use YS in a few different programming languages.
Usage in other languages is similar.

**Python:**
```python
import yamlscript
ys = yamlscript.YAMLScript()
config = ys.load(open('config.yaml').read())
```

**JavaScript/Node:**
```javascript
YS = require('@yaml/yamlscript');
ys = new YS();
config = ys.load(fs.readFileSync('config.yaml', 'utf8'));
```

**Go:**
```go
import "github.com/yaml/yamlscript-go"
data, err := ys.Load(yamlContent)
```

**Ruby:**
```ruby
require 'yamlscript'
ys = YAMLScript.new
config = ys.load(File.read('config.yaml'))
```


## Why Choose YS?

* **🔧 Reliability** -
  Same implementation across all languages means consistent behavior
* **📦 Zero Dependencies** -
  Single shared library with no runtime dependencies
* **🎯 100% YAML Compatible** -
  Works with all your existing YAML files today
* **🚀 Performance** -
  Native compiled code runs as fast or faster than Python/Perl
* **💪 Powerful When Needed** -
  Access to 1000+ built-in functions and full Clojure ecosystem
* **🌐 Universal** -
  One syntax to learn, use everywhere


## Claude Code Plugin

YS has an official [Claude Code](https://claude.ai/code) plugin that
teaches Claude to write idiomatic YAMLScript.
Install it in Claude Code with:

```
/plugin marketplace add yaml/yamlscript
/plugin install ys-skill@yamlscript
```

See [ai/claude/ReadMe.md](ai/claude/ReadMe.md) for more details.


## The YS Repository

The [YS source code repository](https://github.com/yaml/yamlscript)
is a mono-repo containing:

* The YS compiler code
* The YS shared library code
* A YS binding module for each programming language
* The YS test suite
* The YS documentation
* The yamlscript.org website (with docs, blog, wiki, etc)


### `make` It So

The YS repository uses a `Makefile` system to build, test and install its
various offerings.
It installs (locally within this directory) all the dependencies you need to
build and test YS, including every programming language needed by the bindings.

There is a top level `Makefile` and each repo subdirectory has its own
`Makefile`.
When run at the top level, many `make` targets like `test`, `build`, `install`,
`clean`, `distclean`, etc will invoke that target in each relevant subdirectory.

Given that this repository has so few dependencies, you should be able to clone
it and run `make` targets (try `make test`) without any problems.

Use `make speed-diff` to compare Glojure `HEAD^` and `HEAD` against GraalVM
across loading, compilation, execution, and output workloads.
See the [comparison guide](doc/speed-diff.md) for setup and other revisions.


### Contributing to YS

This project aims to have a binding implementation for each every programming
language where YAML is used.

If you would like to contribute a new YS binding for a programming language,
you are encouraged to
[submit a pull request](https://github.com/yaml/yamlscript/pulls) to this
repository.

See the YS [Contributing Guide](
https://github.com/yaml/yamlscript/tree/main/Contributing.md) for more details.


## YS Resources

* [YS Documentation](https://yamlscript.org/doc/)
* [YS Blog](https://yamlscript.org/blog/)
* [Learn YS at Exercism](http://exercism.org/tracks/yamlscript)
* [Example YS Programs on RosettaCode.org](
  https://rosettacode.org/wiki/Category:YAMLScript)


## Authors

* [Ingy döt Net](https://github.com/ingydotnet) - Creator / Lead
* [Ven de Thiel](https://github.com/vendethiel) - Language design mentor
* [Delon R.Newman](https://github.com/delonnewman) - Clojure, Java and Ruby
* [Josephine Pfeiffer](https://github.com/pfeifferj) - Crystal binding
* [Andrew Pam](https://github.com/xanni) - Go binding
* [Kenta Murata](https://github.com/mrkn) - Julia binding
* [José Joaquín Atria](https://github.com/jjatria) - Perl binding
* [tony-o](https://github.com/tony-o) - Raku binding
* [Ethiraric](https://github.com/Ethiraric) - Rust binding


## Copyright and License

Copyright 2022-2025 by Ingy döt Net

This is free software, licensed under:

The MIT (X11) License
