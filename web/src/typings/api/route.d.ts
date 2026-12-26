declare namespace Api {
  /**
   * namespace Route
   *
   * backend api module: "route"
   */
  namespace Route {
    type ElegantConstRoute = import('@elegant-router/types').ElegantConstRoute;

    interface MenuRoute extends ElegantConstRoute {
      id: string;
    }

    interface UserRoute {
      routes: MenuRoute[];
      home: import('@elegant-router/types').LastLevelRouteKey;
      children: MenuRoute[];
    }

    interface UserMenu {
      router: string;
      name: string;
      type: string;
      url: string;
      icon: string;
      homePage: string;
      component: string;
      view: string;
      redirect: string;
      route: boolean;
      hidden: boolean;
      keepAlive: boolean;
      alwaysShow: boolean;
      internalOrExternal: boolean;
      authorizationCode: string;
      authorizationPolicy: string;
      highlight: string;
      powerPattern: string;
      powerParameter: string;
      authority: any;
      children: UserMenu[] | [];
    }
  }
}
