<script setup lang="ts">
withDefaults(defineProps<{
    name: 'chevron-left' | 'chevron-right' | 'pencil' | 'trash' | 'clock' | 'plus' | 'check' | 'close';
    size?: number | string;
}>(), { size: 24 });

const paths = {
    'chevron-left': 'M9 2h2v2H9V6H7v4h2v2h2v2H9v-2H7v-2H5V6h2V4h2Z',
    'chevron-right': 'M5 2h2v2h2v2h2v4H9v2H7v2H5v-2h2v-2h2V6H7V4H5Z',
    pencil: 'M10 1h2v1h1v1h1v2h-2V4h-1V3h-1ZM8 3h2v2H8v2H6v2H4v3h3v-2h2V8h2V6h2v2h-2v2H9v2H7v2H2V9h2V7h2V5h2Z',
    trash: 'M6 1h4v2h4v2H2V3h4ZM3 6h2v7h6V6h2v7h-2v2H5v-2H3Zm4 0h2v6H7Z',
    clock: 'M4 1h8v2H4ZM2 3h2v2H2ZM1 5h2v6H1Zm1 6h2v2H2Zm2 2h8v2H4Zm8-2h2v2h-2Zm1-6h2v6h-2Zm-1-2h2v2h-2ZM7 4h2v4h3v2H7Z',
    plus: 'M7 2h2v5h5v2H9v5H7V9H2V7h5Z',
    check: 'M12 3h2v3h-2v2h-2v2H8v2H6v2H4v-2H2v-2H0V7h2v2h2v2h2V9h2V7h2V5h2Z',
    close: 'M2 2h2v2h2v2h4V4h2V2h2v2h-2v2h-2v4h2v2h2v2h-2v-2h-2v-2H6v2H4v2H2v-2h2v-2h2V6H4V4H2Z',
};
</script>

<template>
    <svg class="pixel-icon" xmlns="http://www.w3.org/2000/svg" :width="size" :height="size"
        viewBox="0 0 16 16" fill="currentColor" stroke="none" shape-rendering="crispEdges"
        aria-hidden="true" focusable="false">
        <path :d="paths[name]" />
    </svg>
</template>
