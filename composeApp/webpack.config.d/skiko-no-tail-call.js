;(function (config) {
    const fs = require("fs");
    const path = require("path");
    const loaderName = "skiko-no-tail-call-loader.cjs";

    function findLoaderPath() {
        let directory = __dirname;
        while (true) {
            const candidates = [
                path.join(directory, "webpack", loaderName),
                path.join(directory, "composeApp", "webpack", loaderName),
            ];
            const loaderPath = candidates.find((candidate) => fs.existsSync(candidate));
            if (loaderPath) {
                return loaderPath;
            }

            const parent = path.dirname(directory);
            if (parent === directory) {
                break;
            }
            directory = parent;
        }

        throw new Error(`Unable to locate composeApp/webpack/${loaderName} from ${__dirname}`);
    }

    config.module = config.module || {};
    config.module.rules = config.module.rules || [];
    config.module.rules.push({
        test: /[\\/]kotlin[\\/](?:skiko|[^\\/]+\.import-object)\.mjs$/,
        use: [{ loader: findLoaderPath() }],
    });
})(config);
