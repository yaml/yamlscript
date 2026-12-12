one

```yaml

foo: bar

```
two


## Interactive compiler explorer

Run `ys` with no arguments (equivalent to `ys --tui`) or open
[the browser explorer](https://yamlscript.org/ys/).
The input is a YAMLScript file, so include its mode tag just as you would
when running `ys -c example.ys`.
New sessions open Parse, Resolve, Build, and Compiled Clojure.
Choose a compiler stage from each output pane to see how the source changes
from parse events into Clojure.
Resizing a pane, including maximizing or restoring it with Ctrl-X,
sets the pretty-printing width to the usable pane width, up to 80 columns.
Live updates compile the input without evaluating the program.

Use the usual input file argument, as in `ys --tui example.ys`, or specify
`--file example.ys`.
Use `ys --tui -` to read from stdin.
Ctrl-Q saves the terminal session in `.ys-tui.yaml` and exits.
Ctrl-Z suspends the terminal TUI. Run `fg` in the shell to resume it.
The browser stores its own session locally.

Select `[Web]` in the terminal to open the current session in the browser.
Select `[Share]` in either interface to copy a link to the current session.
Press Ctrl-S to see and copy the shell command for the active output.
