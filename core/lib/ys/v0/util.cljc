;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v0.util namespace is the YS v0 layer over yamlscript.util.
;; See yamlscript.layer. Definitions that differ in v0 go below inherit!.

(ns ys.v0.util
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.util]))

(layer/inherit! 'ys.v0.util 'yamlscript.util)
