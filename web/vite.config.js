import { defineConfig } from "vite";
import { resolve } from "node:path";

const here = import.meta.dirname;
export default defineConfig({
  build: {
    rollupOptions: {
      input: {
        main: resolve(here, "index.html"),
        terms: resolve(here, "terms.html"),
        settings: resolve(here, "settings.html"),
        testrun: resolve(here, "testrun.html"),
        test: resolve(here, "test.html"),
      },
    },
  },
});
