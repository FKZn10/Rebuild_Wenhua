import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { useFundGuardStore } from '../fundGuard';

export const useProjectStore = defineStore('project-store', () => {
  const fgStore = useFundGuardStore();
  const currentProjectId = ref<number | null>(null);

  const projects = computed(() => fgStore.projects);
  const currentProject = computed(() => projects.value.find(p => p.id === currentProjectId.value) || null);

  function selectProject(id: number | null) {
    currentProjectId.value = id;
  }

  function resetStore() {
    currentProjectId.value = null;
  }

  return {
    projects,
    currentProjectId,
    currentProject,
    selectProject,
    resetStore
  };
});
