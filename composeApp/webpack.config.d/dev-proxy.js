;(function (config) {
    const path = require("path");
    config.resolve = config.resolve || {};
    config.resolve.symlinks = false;
    config.resolve.alias = Object.assign({}, config.resolve.alias, {
        "taipeibus-web-bridge": path.resolve(__dirname, "../../../../composeApp/src/wasmJsMain/js"),
    });
    config.resolve.modules = [
        ...(config.resolve.modules || ["node_modules"]),
        path.resolve(__dirname, "../../node_modules"),
    ];

    if (config.devServer) {
        config.devServer.historyApiFallback = true;
        config.devServer.proxy = [
            {
                context: ["/v1"],
                target: "http://127.0.0.1:8080",
                ws: true,
                changeOrigin: true,
            },
            {
                context: ["/healthz"],
                target: "http://127.0.0.1:8080",
                changeOrigin: true,
            },
        ];
    }
})(config);
