//go:build js && wasm

package main

import (
	"github.com/climit-cc/climit/browser"
	"github.com/climit-cc/climit/profile"
	tui "github.com/yaml/yamlscript/cli/tui"
)

func main() {
	app, err := profile.New(tui.Definition, profile.Services{})
	if err != nil {
		panic(err)
	}
	browser.RunProfile(app)
}
