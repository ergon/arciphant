import { defineComponents } from "blume";
import Tree from "./components/IconTree.ts";

export default defineComponents({
  mdx: {
    // Replace the built-in Tree with a variant whose folders accept an `icon` prop.
    Tree,
  },
});
