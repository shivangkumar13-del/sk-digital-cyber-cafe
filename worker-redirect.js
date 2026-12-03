const DESTINATION = "https://skdigi.pages.dev";

export default {
  async fetch(request) {
    const incoming = new URL(request.url);
    const destination = new URL(DESTINATION);
    destination.pathname = incoming.pathname;
    destination.search = incoming.search;
    return Response.redirect(destination.toString(), 301);
  }
};
