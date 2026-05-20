import { addAPIProvider, addIcon } from '@iconify/vue';
import { OFFLINE_ICON_DATA } from './iconify-offline-icons';

/** Setup the iconify offline */
export function setupIconifyOffline() {
  const { VITE_ICONIFY_URL } = import.meta.env;

  Object.entries(OFFLINE_ICON_DATA).forEach(([name, data]) => {
    addIcon(name, data);
  });

  if (VITE_ICONIFY_URL) {
    addAPIProvider('', { resources: [VITE_ICONIFY_URL] });
  }
}
