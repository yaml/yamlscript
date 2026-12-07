;; This code is licensed under MIT license (See License for details)
;; Copyright 2023-2026 Ingy dot Net

(defproject yamlscript/core "0.3.8"
  :description "Program in YAML — Code is Data"

  :url "https://github.com/yaml/yamlscript"

  :license
  {:name "MIT"
   :url "https://opensource.org/license/mit/"}

  :scm
  {:name "git"
   :url "https://github.com/yaml/yamlscript"
   :tag "clojure"
   :dir ".."}

  ;; src holds the compiler and the engines, lib the portable runtime
  ;; (the ys.vN jars and the Gloat runtime modules ship lib only).
  :source-paths ["src" "lib"]

  :dependencies
  [[org.clojure/clojure "1.12.0"]
   [org.clojure/data.csv "1.1.0"]
   [org.clojure/data.json "2.4.0"]
   [clj-commons/clj-yaml "1.0.27"]
   [cc.clojure/grenadine "0.1.12"]
   [org.flatland/ordered "1.15.11"]
   [org.yamlstar/snakeyaml-engine "3.2.1"]
   [babashka/babashka.pods "0.2.0"]
   [babashka/fs "0.5.26"]
   [babashka/process "0.6.23"]
   [org.clj-commons/digest "1.4.100"]
   [org.babashka/http-client "0.4.23"]
   [org.babashka/sci "0.10.47"]
   [org.clojure/tools.cli "1.0.219"]
   [clojure.java-time "1.4.3"]]

  :plugins
  [[lein-exec "0.3.7"]
   [reifyhealth/lein-git-down "0.4.1"]
   [dev.weavejester/lein-cljfmt "0.11.2"]
   [io.github.borkdude/lein-lein2deps "0.1.0"]]

  :prep-tasks [["lein2deps" "--write-file" "deps.edn" "--print" "false"]]

  :repositories [["public-github" {:url "https://github.com"}]]

  :global-vars {*warn-on-reflection* true}

  :profiles
  {:dev
   {:dependencies
    [[pjstadig/humane-test-output "0.11.0"]]
    :injections [(require 'pjstadig.humane-test-output)
                 (pjstadig.humane-test-output/activate!)]}

   :repl
   {:repl-options
    {:init
     (do
       (require 'pjstadig.humane-test-output)
       (pjstadig.humane-test-output/activate!)
       (require 'yamlscript.test-runner))}}})
