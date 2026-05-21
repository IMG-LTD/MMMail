import NProgress from 'nprogress';

/** Setup plugin NProgress */
export function setupNProgress() {
  NProgress.configure({
    barSelector: '.bar',
    easing: 'ease',
    showSpinner: false,
    speed: 500,
    spinnerSelector: '.spinner',
    template: '<div class="bar" aria-hidden="true"><div class="peg"></div></div>'
  });

  // mount on window
  window.NProgress = NProgress;
}
