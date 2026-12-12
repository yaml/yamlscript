//go:build !wasip1

package goyamlparser

import (
	_ "embed"

	"github.com/climit-cc/climit/profile"
)

//go:embed definition.yaml
var Definition []byte

// StartCompilerTUI returns an error message to the Glojure CLI.
func StartCompilerTUI(filename string) string {
	app, err := profile.New(Definition, profile.Services{})
	if err == nil {
		var args []string
		if filename != "" {
			args = []string{"--", filename}
		}
		err = app.Start(args, profile.Options{ShareBaseURL: "https://yamlscript.org/ys/"})
	}
	if err != nil {
		return err.Error()
	}
	return ""
}
