// STUB for tools/typecheck.sh, from memory of navigation 2.8.5.
package androidx.navigation
import android.os.Bundle
class NavDestination{ val id=0; val route:String?=null }
class NavGraph{ companion object{ fun NavGraph.findStartDestination():NavDestination=NavDestination() } }
class NavBackStackEntry{ val id:String=""; val arguments:Bundle?=null; val destination=NavDestination() }
class PopUpToBuilder{ var inclusive=false; var saveState=false }
class NavOptionsBuilder{ var launchSingleTop=false; var restoreState=false; fun popUpTo(id:Int,popUpToBuilder:PopUpToBuilder.()->Unit={}){} }
open class NavController{ val graph=NavGraph(); val currentBackStackEntry:NavBackStackEntry?=null; fun navigate(route:String,builder:NavOptionsBuilder.()->Unit){}; fun popBackStack():Boolean=true }
class NavHostController:NavController()
class NavGraphBuilder
abstract class NavType<T>{ companion object{ val IntType:NavType<Int> = object:NavType<Int>(){} } }
class NavArgumentBuilder{ var type:NavType<*>?=null }
class NamedNavArgument
fun navArgument(name:String,builder:NavArgumentBuilder.()->Unit)=NamedNavArgument()
