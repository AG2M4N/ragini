// STUB for tools/typecheck.sh, from memory of navigation-compose 2.8.5.
package androidx.navigation.compose
import androidx.compose.animation.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.navigation.*
class NavDeepLink
@Composable fun rememberNavController():NavHostController=remember{NavHostController()}
@Composable fun NavController.currentBackStackEntryAsState():State<NavBackStackEntry?> = remember{mutableStateOf(null)}
@Composable fun NavHost(navController:NavHostController,startDestination:String,modifier:Modifier=Modifier,contentAlignment:Alignment=Alignment.TopStart,route:String?=null,enterTransition:AnimatedContentTransitionScope<NavBackStackEntry>.()->EnterTransition={EnterTransition.None},exitTransition:AnimatedContentTransitionScope<NavBackStackEntry>.()->ExitTransition={ExitTransition.None},popEnterTransition:AnimatedContentTransitionScope<NavBackStackEntry>.()->EnterTransition=enterTransition,popExitTransition:AnimatedContentTransitionScope<NavBackStackEntry>.()->ExitTransition=exitTransition,builder:NavGraphBuilder.()->Unit){}
fun NavGraphBuilder.composable(route:String,arguments:List<NamedNavArgument> = emptyList(),deepLinks:List<NavDeepLink> = emptyList(),enterTransition:(AnimatedContentTransitionScope<NavBackStackEntry>.()->EnterTransition?)?=null,exitTransition:(AnimatedContentTransitionScope<NavBackStackEntry>.()->ExitTransition?)?=null,content:@Composable AnimatedContentScope.(NavBackStackEntry)->Unit){}
