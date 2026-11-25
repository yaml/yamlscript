;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v0.io namespace is the YS v0 layer over yamlscript.io.
;; See yamlscript.layer. Definitions that differ in v0 go below inherit!.

(ns ys.v0.io
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.io]))

(layer/inherit! 'ys.v0.io 'yamlscript.io)
