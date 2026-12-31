server {
    {{ if not .ssl }}
    listen {{ .port }} default_server;
    listen [::]:{{ .port }} default_server;
    {{ else }}
    listen {{ .port }} default_server ssl;
    listen [::]:{{ .port }} default_server ssl;
    http2 on;
    {{ end }}

    include /etc/nginx/includes/server_params.conf;
    include /etc/nginx/includes/proxy_params.conf;

    {{ if .ssl }}
    include /etc/nginx/includes/ssl_params.conf;

    ssl_certificate /ssl/{{ .certfile }};
    ssl_certificate_key /ssl/{{ .keyfile }};
    {{ end }}

    # The client is built for the site root, which is where this serves it, so
    # nothing in the responses needs rewriting on the way out.
    location / {
        proxy_pass http://backend;
    }
}
