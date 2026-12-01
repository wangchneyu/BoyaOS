import { createRouter, createWebHistory } from 'vue-router'
import TodayView from '@/views/TodayView.vue'
import FocusView from '@/views/FocusView.vue'
import VocabView from '@/views/VocabView.vue'
import SentenceView from '@/views/SentenceView.vue'
import JournalView from '@/views/JournalView.vue'
import KnowledgeGraphView from '@/views/KnowledgeGraphView.vue'
import WellnessView from '@/views/WellnessView.vue'
import InsightsRoadmapView from '@/views/InsightsRoadmapView.vue'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'today', component: TodayView },
    { path: '/focus', name: 'focus', component: FocusView },
    { path: '/vocab', name: 'vocab', component: VocabView },
    { path: '/sentences', name: 'sentences', component: SentenceView },
    { path: '/graph', name: 'graph', component: KnowledgeGraphView },
    { path: '/wellness', name: 'wellness', component: WellnessView },
    { path: '/journal', name: 'journal', component: JournalView },
    { path: '/insights', name: 'insights', component: InsightsRoadmapView }
  ]
})
