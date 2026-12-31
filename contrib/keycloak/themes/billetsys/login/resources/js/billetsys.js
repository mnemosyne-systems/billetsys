/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

/*
 * Applies the billetsys branding to the Keycloak login pages: the colors, the
 * installation name as the title, and the logo on the left of the title.
 *
 * The branding last seen is applied at once from localStorage, so a custom
 * branding does not flash the defaults, and is then refreshed from the
 * public /api/public/branding endpoint of the billetsys backend.
 */
(function () {
  'use strict';

  var STORAGE_KEY = 'billetsys-branding';
  var DEFAULT_NAME = 'billetsys';
  var HEX = /^#[0-9a-fA-F]{6}$/;
  // The billetsys logo shipped with this theme, next to this script.
  var DEFAULT_LOGO = document.currentScript.src.replace(/js\/billetsys\.js(\?.*)?$/, 'img/logo.svg');

  var titleText = null;
  var titleLogo = null;
  var pageTitle = null;

  // The same rule as the billetsys frontend (App.tsx): dark text on light colors, white otherwise.
  function contrast(hex) {
    var red = parseInt(hex.slice(1, 3), 16);
    var green = parseInt(hex.slice(3, 5), 16);
    var blue = parseInt(hex.slice(5, 7), 16);
    return (red * 299 + green * 587 + blue * 114) / 1000 >= 186 ? '#111827' : '#ffffff';
  }

  function valid(branding) {
    return !!branding && HEX.test(branding.headerFooterColor) && HEX.test(branding.headersColor) &&
      HEX.test(branding.buttonsColor);
  }

  function applyColors(branding) {
    var style = document.documentElement.style;
    style.setProperty('--billetsys-header', branding.headerFooterColor);
    style.setProperty('--billetsys-header-text', contrast(branding.headerFooterColor));
    style.setProperty('--billetsys-heading', branding.headersColor);
    style.setProperty('--billetsys-button', branding.buttonsColor);
    style.setProperty('--billetsys-button-text', contrast(branding.buttonsColor));
  }

  // The installation name and logo, or the billetsys ones when none are set.
  function applyNameAndLogo(branding) {
    if (!titleText) {
      return;
    }
    var name = branding && typeof branding.name === 'string' && branding.name.trim() ? branding.name.trim() : DEFAULT_NAME;
    titleText.textContent = name;
    document.title = pageTitle.original ? pageTitle.text.split(pageTitle.original).join(name) : pageTitle.text;
    var logo = branding && typeof branding.logo === 'string' && /^data:image\//.test(branding.logo) ? branding.logo : DEFAULT_LOGO;
    if (titleLogo.getAttribute('src') !== logo) {
      titleLogo.src = logo;
    }
  }

  // Puts the logo and the name side by side in the title above the login box.
  function setUpTitle() {
    var title = document.getElementById('kc-header-wrapper');
    if (!title) {
      return;
    }
    var original = title.textContent.trim();
    pageTitle = { text: document.title, original: original };

    titleLogo = document.createElement('img');
    titleLogo.className = 'billetsys-logo';
    titleLogo.alt = '';
    titleLogo.onerror = function () {
      titleLogo.onerror = null;
      titleLogo.src = DEFAULT_LOGO;
    };

    titleText = document.createElement('span');
    titleText.textContent = original || DEFAULT_NAME;

    title.textContent = '';
    title.appendChild(titleLogo);
    title.appendChild(titleText);
  }

  var stored = null;
  try {
    stored = JSON.parse(window.localStorage.getItem(STORAGE_KEY));
  } catch (e) {
    // Nothing stored; the stylesheet defaults apply.
  }
  if (valid(stored)) {
    applyColors(stored);
  } else {
    stored = null;
  }

  function load() {
    var source = document.querySelector('[data-billetsys-api]');
    var api = source ? source.getAttribute('data-billetsys-api') : null;
    // Other machines reach Keycloak and billetsys on one https address.
    if (window.location.protocol === 'https:' && /^http:\/\/localhost(:|\/|$)/.test(api || '')) {
      api = window.location.origin;
    }
    setUpTitle();
    applyNameAndLogo(stored);
    if (!api || !window.fetch) {
      return;
    }
    window.fetch(api.replace(/\/+$/, '') + '/api/public/branding', { credentials: 'omit' })
      .then(function (response) { return response.ok ? response.json() : null; })
      .then(function (branding) {
        if (!valid(branding)) {
          return;
        }
        applyColors(branding);
        applyNameAndLogo(branding);
        try {
          window.localStorage.setItem(STORAGE_KEY, JSON.stringify(branding));
        } catch (e) {
          // Storage unavailable; the branding still applies to this page.
        }
      })
      .catch(function () {
        // The backend is not reachable; keep the current branding.
      });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', load);
  } else {
    load();
  }
})();
