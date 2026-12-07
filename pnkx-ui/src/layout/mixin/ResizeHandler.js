import store from '@/store'

const drawerViewport = window.matchMedia('(width < 992px)')

export default {
    watch: {
        $route() {
            if (this.device === 'mobile' && this.sidebar.opened) {
                store.dispatch('app/closeSideBar', {withoutAnimation: false})
            }
        }
    },
    beforeMount() {
        this.$_resizeHandler()
        drawerViewport.addEventListener('change', this.$_resizeHandler)
    },
    beforeUnmount() {
        drawerViewport.removeEventListener('change', this.$_resizeHandler)
    },
    methods: {
        $_resizeHandler() {
            store.dispatch('app/toggleDevice', drawerViewport.matches ? 'mobile' : 'desktop')
        }
    }
}
