// STUB for tools/typecheck.sh, from memory of material3 1.3.1.
@file:OptIn(ExperimentalMaterial3Api::class)
package androidx.compose.material3.pulltorefresh
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
@ExperimentalMaterial3Api interface PullToRefreshState
@ExperimentalMaterial3Api @Composable fun rememberPullToRefreshState():PullToRefreshState=object:PullToRefreshState{}
@ExperimentalMaterial3Api object PullToRefreshDefaults{ @Composable fun Indicator(state:PullToRefreshState,isRefreshing:Boolean,modifier:Modifier=Modifier,containerColor:Color=Color.Red,color:Color=Color.Red,threshold:Dp=1.dp){} }
@ExperimentalMaterial3Api @Composable fun PullToRefreshBox(isRefreshing:Boolean,onRefresh:()->Unit,modifier:Modifier=Modifier,state:PullToRefreshState=rememberPullToRefreshState(),contentAlignment:Alignment=Alignment.TopStart,indicator:@Composable BoxScope.()->Unit={},content:@Composable BoxScope.()->Unit){}
