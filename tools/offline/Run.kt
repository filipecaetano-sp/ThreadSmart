import kotlin.test.Test
fun main() {
 var pass=0; var fail=0
 val names=listOf("br.com.threadsmart.core.AccountGuardianTest","br.com.threadsmart.core.AcessibilidadeTest","br.com.threadsmart.core.ClassificadorCurtidaTest","br.com.threadsmart.core.ClassificadorRelevanciaTest","br.com.threadsmart.core.CodificadorDeConfiguracoesTest","br.com.threadsmart.core.ConfiguracoesAppTest","br.com.threadsmart.core.DetectorDuplicatasTest","br.com.threadsmart.core.DetectorRestricoesTest","br.com.threadsmart.core.GerenciadorDeSessaoTest","br.com.threadsmart.core.MaquinaDeEstadosTest","br.com.threadsmart.core.RepositorioEEstatisticasTest")
 for (name in names) {
  val c=Class.forName(name)
  for(m in c.declaredMethods.filter { it.isAnnotationPresent(Test::class.java) }.sortedBy { it.name }) {
   try { m.invoke(c.getDeclaredConstructor().newInstance()); pass++ } catch (e:Throwable) { fail++; println("FAIL $name.${m.name}: ${e.cause ?: e}") }
  }
 }
 println("PASS=$pass FAIL=$fail"); check(fail==0)
}
