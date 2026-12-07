# SmartBuy AI Frontend Nginx Production Image
FROM nginx:1.27-alpine

RUN rm -rf /usr/share/nginx/html/*

COPY *.html /usr/share/nginx/html/
COPY admin /usr/share/nginx/html/admin
COPY assets /usr/share/nginx/html/assets
COPY css /usr/share/nginx/html/css
COPY js /usr/share/nginx/html/js
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://127.0.0.1/healthz || exit 1
