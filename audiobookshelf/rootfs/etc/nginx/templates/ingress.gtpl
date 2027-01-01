server {
    listen {{ .interface }}:{{ .port }} default_server;

    include /etc/nginx/includes/server_params.conf;

    # Home Assistant compresses for the browser, and would unpack this first.
    gzip off;

    allow   172.30.32.2;
    deny    all;

    # Redirects are left without a host. NGINX would add the port it listens on
    # otherwise, which is of no use to a browser.
    absolute_redirect off;

    # Session cookies stay with this app, see the maps in upstream.conf.
    proxy_cookie_path ~^/$ {{ .entry }}/;

    # What Audiobookshelf itself answers. It is not aware of the Ingress path,
    # which Home Assistant strips off before a request arrives here.
    location ~ ^/(?:api|auth|feed|hls|public|socket\.io)/ {
        include /etc/nginx/includes/proxy_params.conf;
        proxy_set_header Cookie $ingress_cookie;
        proxy_redirect http://$http_host/ {{ .entry }}/;
        proxy_redirect https://$http_host/ {{ .entry }}/;
        proxy_redirect / {{ .entry }}/;
        proxy_pass http://backend;
    }

    location ~ ^/(?:healthcheck|init|logout|ping|status)$ {
        include /etc/nginx/includes/proxy_params.conf;
        proxy_set_header Cookie $ingress_cookie;
        proxy_pass http://backend;
    }

    # Everything else is the web client, which has a copy of its own that is
    # set up for the Ingress path, and expects to see it.
    location / {
        include /etc/nginx/includes/proxy_params.conf;
        proxy_set_header Cookie $ingress_cookie;
        proxy_redirect http://$http_host/ /;
        proxy_redirect https://$http_host/ /;
        proxy_pass http://ingress_client{{ .entry }}$ingress_client_uri;
    }

    # These are where a session that has ended, or was never ours, is dealt
    # with. Cookies by the same names on the address of Home Assistant are
    # removed, as they would have the client go around in circles. Earlier
    # versions of Audiobookshelf left one there.
    location ~ ^/(?:login|internal-api/refresh)$ {
        include /etc/nginx/includes/proxy_params.conf;
        proxy_set_header Cookie $ingress_cookie;
        proxy_redirect http://$http_host/ /;
        proxy_redirect https://$http_host/ /;
        proxy_pass http://ingress_client{{ .entry }}$request_uri;

        add_header Set-Cookie "access_token=; Path=/; Max-Age=0" always;
        add_header Set-Cookie "refresh_token=; Path=/; Max-Age=0" always;

        # NGINX forgets about the ones set for the whole server as soon as a
        # location adds one of its own.
        add_header X-Content-Type-Options nosniff always;
        add_header X-Robots-Tag none always;
    }

    # The service worker is for using the client while offline, and for having
    # it as an app of its own. Neither works for a panel in Home Assistant.
    location = /sw.js {
        return 404;
    }
}
