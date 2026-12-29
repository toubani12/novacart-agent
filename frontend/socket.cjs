// Dans l’image locale, remplacer toute adresse fournie par le navigateur avant Next.js.
const {subscribe} = require("node:diagnostics_channel");
subscribe("http.server.request.start", ({request,socket}) => {
  request.headers["x-nova-socket"] = socket.remoteAddress ?? "";
});
process.env.NOVA_SOCKET = "1";
