(() => {
  'use strict';
  const content = document.getElementById('reader-content');
  const bridge = window.NativeReader;
  const generation = Number(document.body.dataset.generation);
  let page = 0;
  let count = 1;
  let stride = 1;
  let columns = Math.max(1, Math.min(2, Number(document.body.dataset.columns)));
  let initialized = false;
  let resizeTimer;

  function notify() {
    if (bridge) bridge.position(generation, page, count, columns);
  }
  function display() {
    content.style.transform = `translate3d(${-page * stride}px, 0, 0)`;
    requestAnimationFrame(() => requestAnimationFrame(notify));
  }
  function layout() {
    const oldFraction = page / Math.max(1, count - 1);
    content.style.transform = 'none';
    const available = Math.max(80, Number(document.body.dataset.width) - 48);
    content.style.height = `${Math.max(80, Number(document.body.dataset.height) - 48)}px`;
    const gap = 32;
    const width = (available - gap * (columns - 1)) / columns;
    content.style.width = `${available}px`;
    content.style.columnWidth = `${width}px`;
    content.style.columnGap = `${gap}px`;
    stride = width + gap;
    count = Math.max(1, Math.ceil((content.scrollWidth + gap - 1) / stride));
    if (!initialized) {
      const initial = Number(document.body.dataset.page);
      const fraction = Number(document.body.dataset.fraction);
      page = initial < 0 ? Math.max(0, count - columns) : fraction >= 0 ? Math.round(fraction * Math.max(0, count - 1)) : initial;
      initialized = true;
    } else page = Math.round(oldFraction * Math.max(0, count - 1));
    page = Math.max(0, Math.min(Math.max(0, count - 1), page));
    if (columns === 2) page -= page % 2;
    display();
  }

  window.readerPager = {
    turn(forward) {
      const next = page + (forward ? columns : -columns);
      if (next < 0 || next >= count) {
        if (bridge) bridge.boundary(generation, Boolean(forward));
      } else { page = next; display(); }
    },
    go(next) {
      page = Math.max(0, Math.min(count - 1, Number(next) || 0));
      if (columns === 2) page -= page % 2;
      display();
    },
    anchor(id) {
      const target = document.getElementById(id);
      if (target) {
        const range = document.createRange();
        range.selectNodeContents(target);
        const rect = range.getBoundingClientRect();
        page = Math.max(0, Math.min(count - 1, Math.floor((rect.left + page * stride - 24) / stride)));
        if (columns === 2) page -= page % 2;
      }
      display();
    },
  };

  let start = null;
  let moved = false;
  document.addEventListener('touchstart', event => {
    if (event.touches.length === 1) {
      start = { x: event.touches[0].clientX, y: event.touches[0].clientY };
      moved = false;
    } else start = null;
  }, { passive: true });
  document.addEventListener('touchmove', event => {
    if (!start || event.touches.length !== 1) return;
    const dx = event.touches[0].clientX - start.x;
    const dy = event.touches[0].clientY - start.y;
    if (Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy)) {
      moved = true;
      event.preventDefault();
    }
  }, { passive: false });
  document.addEventListener('touchend', event => {
    if (start && moved && event.changedTouches.length) {
      const dx = event.changedTouches[0].clientX - start.x;
      if (Math.abs(dx) > 48 && bridge) {
        const rtl = document.body.dataset.direction === 'rtl';
        bridge.turn(generation, rtl ? dx > 0 : dx < 0);
      }
    }
    start = null;
  }, { passive: true });
  document.addEventListener('click', event => {
    if (!event.target.closest('a') && !moved && bridge) bridge.tap(generation);
  });
  window.addEventListener('resize', () => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(layout, 100);
  });
  const images = [...content.querySelectorAll('img')].map(image => image.complete ? Promise.resolve() : new Promise(resolve => {
    image.addEventListener('load', resolve, { once: true });
    image.addEventListener('error', resolve, { once: true });
  }));
  Promise.all([document.fonts.ready, ...images]).then(() => requestAnimationFrame(layout));
  setTimeout(() => { if (!initialized) layout(); }, 1800);
})();
