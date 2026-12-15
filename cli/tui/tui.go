//go:build !wasip1

package goyamlparser

import (
	_ "embed"

	"github.com/climit-cc/climit"
	"github.com/climit-cc/climit/profile"
)

//go:embed climit.yaml
var Definition []byte

// StartCompilerTUI returns an error message to the Glojure CLI.
func StartCompilerTUI(filename string) string {
	app, err := profile.New(Definition, profile.Services{})
	if err == nil {
		err = app.Start(nil, profile.Options{Input: climit.StartInput{File: filename}})
	}
	if err != nil {
		return err.Error()
	}
	return ""
}
