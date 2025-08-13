(function () {
    var keycloak = new Keycloak({
        url: 'http://localhost:8081',
        realm: 'FSA',
        clientId: 'fsa-client'
    });

    keycloak.init({
        onLoad: 'check-sso',
        pkceMethod: 'S256',
        checkLoginIframe: false,
        silentCheckSsoRedirectUri: window.location.origin + '/silent-check-sso.html'

    }).then(function (authenticated) {
        if (authenticated) {
            sessionStorage.setItem('kc_access_token', keycloak.token);
            window.kcToken = keycloak.token;
        }

        // Обновляем токен заранее
        setInterval(function () {
            keycloak.updateToken(60).then(function (refreshed) {
                if (refreshed) {
                    sessionStorage.setItem('kc_access_token', keycloak.token);
                    window.kcToken = keycloak.token;
                }
            }).catch(function () {
                keycloak.login(); // сессия истекла — отправим на логин
            });
        }, 30000);

        window.angular.module('tasklist').config(['$httpProvider', function ($httpProvider) {
            $httpProvider.interceptors.push(function () {
                return {
                    request: function (config) {
                        var t = sessionStorage.getItem('kc_access_token');
                        if (t && config && config.url && config.url.indexOf('/engine-rest') !== -1) {
                            config.headers = config.headers || {};
                            config.headers.Authorization = 'Bearer ' + t;
                        }
                        return config;
                    }
                };
            });
        }]);
    });
})();
