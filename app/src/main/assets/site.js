// Tweaks for the wrapped site. This runs on each of its pages once the HTML is ready, and again
// once the page has fully loaded, to catch anything its own scripts add late. Errors are caught
// and logged to the console, so a tweak that no longer matches can't break the page.
// These are the MAUI build's tweaks.

// Hide the embedded YouTube video.
var video = document.querySelector('div:has(iframe[src*=youtube])');
if (video) video.style.display = 'none';

// The top bar in the app's dark red.
var topbar = document.querySelector('.topbar-container');
if (topbar) topbar.style.background = 'linear-gradient(#531b1b, #350101)';
