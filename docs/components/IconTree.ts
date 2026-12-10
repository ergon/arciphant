/**
 * The `Tree` override registered in ../components.ts: our Tree wrapper with the
 * `Tree.File` / `Tree.Folder` sub-parts attached. Blume plans overrides
 * statically, so composing them inline in components.ts (e.g. with
 * `Object.assign`) is rejected — it has to happen in its own module.
 */
import TreeFile from "blume/components/content/TreeFile.astro";
import Tree from "./Tree.astro";
import TreeFolder from "./TreeFolder.astro";

export default Object.assign(Tree, { File: TreeFile, Folder: TreeFolder });
