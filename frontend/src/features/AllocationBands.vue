<template>
  <svg class="allocation-bands" viewBox="0 0 800 600" preserveAspectRatio="none" fill="none" aria-hidden="true">
    <defs>
      <linearGradient id="disc" x2="0" y2="1">
        <stop stop-color="#fff3c9"/><stop offset="1" stop-color="#eada99" stop-opacity=".05"/>
      </linearGradient>
      <linearGradient id="tide" x2="1" y2=".3">
        <stop stop-color="#a1f7d5"/><stop offset=".45" stop-color="#55bfa7"/><stop offset="1" stop-color="#ffe9ac"/>
      </linearGradient>
    </defs>
    <circle cx="542" cy="205" r="89" fill="url(#disc)" opacity=".94"/>
    <g stroke="#dbffea" opacity=".16">
      <circle v-for="i in 3" :key="i" cx="542" cy="205" :r="106+i*i*11"/>
      <path d="M542 0V380M0 205H800" stroke-dasharray="2 8"/>
    </g>
    <g class="band base" stroke="#8ee9cb" stroke-width=".85" stroke-opacity=".48">
      <path v-for="i in 44" :key="i"
        :d="`M-10 ${230+i*4} C245 ${-70+i*9} 310 ${470-i*3} 810 ${130+i*5}`"/>
    </g>
    <g class="band middle" stroke="url(#tide)" stroke-width="1.25">
      <path v-for="i in 54" :key="i"
        :d="`M-10 ${290+i*5} C270 ${540-i*5} 500 ${54+i*7} 810 ${206+i*2}`"/>
    </g>
    <g class="band top" stroke="#59d5b9" stroke-opacity=".55">
      <path v-for="i in 48" :key="i"
        :d="`M-10 ${450+i*5} C220 ${230+i*4} 600 ${685-i*4} 810 ${324+i*6}`"/>
    </g>
  </svg>
</template>
