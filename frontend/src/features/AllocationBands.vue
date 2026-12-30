<template>
  <svg class="allocation-bands" viewBox="0 0 800 600" fill="none" aria-hidden="true">
    <defs>
      <radialGradient id="sunlight">
        <stop stop-color="#ffdc94" stop-opacity=".46"/>
        <stop offset="1" stop-color="#f9d18a" stop-opacity="0"/>
      </radialGradient>
      <linearGradient id="disc" x2="0" y2="1">
        <stop stop-color="#fff7da"/><stop offset="1" stop-color="#ffcd80"/>
      </linearGradient>
      <linearGradient id="tide">
        <stop stop-color="#4aaea1"/><stop offset=".65" stop-color="#ffe2a2"/><stop offset="1" stop-color="#80debf"/>
      </linearGradient>
    </defs>
    <circle cx="550" cy="222" r="240" fill="url(#sunlight)"/>
    <g stroke="#edffe9" opacity=".24">
      <circle v-for="r in [107, 151, 224]" :key="r" cx="550" cy="222" :r="r" stroke-dasharray="1 5"/>
      <path d="M550 0V400 M0 222H800" stroke-dasharray="2 9"/>
    </g>
    <circle cx="550" cy="222" r="74" fill="url(#disc)"/>
    <g class="band base">
      <path fill="#307b72" d="M0 255Q132 144 302 267T580 250Q706 151 800 180V600H0Z"/>
      <path v-for="i in 40" :key="i" stroke="url(#tide)" stroke-opacity=".7"
        :d="`M0 ${255+i*4}Q132 ${144+i*6} 302 ${267+i*2}T580 ${250+i*3}Q706 ${151+i*6} 800 ${180+i*4}`"/>
    </g>
    <g class="band middle">
      <path fill="#115956" d="M0 392C205 500 264 196 516 293S723 352 800 303V600H0Z"/>
      <path v-for="i in 42" :key="i" stroke="#82ead3" stroke-opacity=".55"
        :d="`M0 ${392+i*3}C205 ${500-i} 264 ${196+i*6} 516 ${293+i*5}S723 ${352+i*2} 800 ${303+i*3}`"/>
    </g>
    <g class="band top">
      <path fill="#0b343b" d="M0 336C260 265 308 580 602 426Q734 360 800 395V600H0Z"/>
      <path v-for="i in 44" :key="i" stroke="url(#tide)" stroke-opacity=".48"
        :d="`M0 ${336+i*5}C260 ${265+i*8} 308 ${580+i*2} 602 ${426+i*3}Q734 ${360+i*3} 800 ${395+i*6}`"/>
    </g>
  </svg>
</template>
