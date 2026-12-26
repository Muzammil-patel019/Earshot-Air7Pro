// Loads a page's files past the browser cache, so live edits always show up.
const fresh = `?v=${Date.now()}`;
{
  const { styles, scripts } = document.currentScript.dataset;
  for (const name of styles.split(" "))
    document.write(`<link rel="stylesheet" href="${name}.css${fresh}">`);
  for (const name of scripts.split(" "))
    document.write(`<script defer src="js/${name}.js${fresh}"><\/script>`);
}
