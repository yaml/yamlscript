;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v1.json namespace is the YS v1 layer over yamlscript.json.
;; See yamlscript.layer. Definitions that differ in v1 go below inherit!.

(ns ys.v1.json
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.json]))

(layer/inherit! 'ys.v1.json 'yamlscript.json)
