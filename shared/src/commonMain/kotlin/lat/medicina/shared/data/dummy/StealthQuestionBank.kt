package lat.medicina.shared.data.dummy

import lat.medicina.shared.domain.model.IdeologyAlignment
import lat.medicina.shared.domain.model.StealthOption
import lat.medicina.shared.domain.model.StealthQuestion

object StealthQuestionBank {
    val questions = listOf(
        StealthQuestion("q_island_book", "Si quedaras atrapado en una isla desierta, ¿qué lectura preferirías tener?", listOf(
            StealthOption("q_island_1", "Las venas abiertas de América Latina o El Capital", IdeologyAlignment.LEFT_WING),
            StealthOption("q_island_2", "La Riqueza de las Naciones o Padre Rico, Padre Pobre", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_island_3", "Un manual para hacer fuego y destilar agua", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_found_money", "Te encuentras un billete de $100 en la acera sin dueño a la vista. ¿Qué es lo más justo?", listOf(
            StealthOption("q_money_1", "Repartirlo en partes iguales entre todos los que iban pasando", IdeologyAlignment.LEFT_WING),
            StealthOption("q_money_2", "Quedártelo e invertirlo: el que lo encuentra asume el riesgo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_money_3", "Gastarlo hoy mismo antes de que la inflación se lo coma", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_bread_price", "Cuando sube el precio del pan en la panadería, ¿cuál es tu primera sospecha?", listOf(
            StealthOption("q_bread_1", "Especulación de los empresarios y acaparamiento", IdeologyAlignment.LEFT_WING),
            StealthOption("q_bread_2", "El Banco Central imprimió demasiados billetes sin respaldo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_bread_3", "Subió la harina importada o faltó levadura", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_monopoly_game", "Jugando Monopoly en familia, alguien se queda sin dinero en la tercera vuelta. ¿Qué propones?", listOf(
            StealthOption("q_monopoly_1", "Cobrarle un impuesto a los que tienen hoteles para rescatarlo", IdeologyAlignment.LEFT_WING),
            StealthOption("q_monopoly_2", "Que hipoteque sus calles o quede eliminado; así son los negocios", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_monopoly_3", "Dejar de jugar porque ese juego siempre termina en pelea", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_ants_grasshopper", "En la fábula de la cigarra y la hormiga, llega el invierno y la cigarra no tiene comida. ¿Qué debe pasar?", listOf(
            StealthOption("q_ants_1", "El hormiguero debe garantizarle una ración básica digna", IdeologyAlignment.LEFT_WING),
            StealthOption("q_ants_2", "La hormiga trabajó todo el verano; no está obligada a regalar nada", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_ants_3", "Que la cigarra dé un concierto a cambio de un plato de sopa", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_group_project", "En un trabajo grupal de la universidad, dos personas hicieron todo y tres no hicieron nada. ¿Cómo debería calificar el profesor?", listOf(
            StealthOption("q_group_1", "Ponerle la misma nota a todo el equipo para fomentar la solidaridad", IdeologyAlignment.LEFT_WING),
            StealthOption("q_group_2", "Aprobar solo a los dos que trabajaron y aplazar al resto", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_group_3", "Cobrarle a los flojos por poner sus nombres en la portada", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_lottery_win", "Te ganas $10 millones en la lotería mañana mismo. ¿Cuál es tu mayor preocupación?", listOf(
            StealthOption("q_lottery_1", "Asegurarme de que el Estado reciba su parte justa para obras sociales", IdeologyAlignment.LEFT_WING),
            StealthOption("q_lottery_2", "Abrir una cuenta en el extranjero antes de que me lo quiten en impuestos", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_lottery_3", "No contárselo ni a mi familia para que no me pidan prestado", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_traffic_jam", "Hay un embotellamiento insoportable en la autopista todos los lunes. ¿Cuál es la solución?", listOf(
            StealthOption("q_traffic_1", "Prohibir los carros privados en horas pico y subsidiar el transporte público", IdeologyAlignment.LEFT_WING),
            StealthOption("q_traffic_2", "Construir autopistas privadas con peaje dinámico según la demanda", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_traffic_3", "Salir media hora más temprano y poner un podcast", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_space_travel", "Un multimillonario construye un cohete privado para ir a Marte. ¿Qué opinas al respecto?", listOf(
            StealthOption("q_space_1", "Es inmoral gastar eso en el espacio mientras haya pobreza en la Tierra", IdeologyAlignment.LEFT_WING),
            StealthOption("q_space_2", "Es su dinero y su innovación empujará la tecnología para todos", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_space_3", "Me da igual mientras no me toque pagar el pasaje", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_restaurant_bill", "Sales a cenar con 8 amigos: algunos pidieron langosta y otros solo agua. Llega la cuenta. ¿Cómo se paga?", listOf(
            StealthOption("q_bill_1", "Se divide en partes iguales; el que ganó más este mes cubre la diferencia", IdeologyAlignment.LEFT_WING),
            StealthOption("q_bill_2", "Cada quien paga exactamente lo que consumió y su propia propina", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_bill_3", "Hacerme el loco mirando el teléfono hasta que alguien tome la iniciativa", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_coffee_price", "Una cafetería de moda vende el café a $7 USD cuando en la esquina cuesta $1.50 USD. ¿Qué piensas?", listOf(
            StealthOption("q_coffee_1", "Debería existir una ley de precios máximos para productos básicos", IdeologyAlignment.LEFT_WING),
            StealthOption("q_coffee_2", "Si la gente lo paga voluntariamente, el dueño hace bien en cobrarlo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_coffee_3", "Prepararme el café en mi casa y llevarlo en un termo", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_rainy_umbrella", "Empieza a llover torrencialmente a la salida del metro y un vendedor sube el precio de los paraguas al triple. ¿Cómo lo ves?", listOf(
            StealthOption("q_umbrella_1", "Un delito de usura aprovechándose de la necesidad del pueblo", IdeologyAlignment.LEFT_WING),
            StealthOption("q_umbrella_2", "Oferta y demanda pura: tuvo la visión de llevar paraguas cuando nadie más lo hizo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_umbrella_3", "Correr bajo los techos hasta llegar a casa mojado", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_robot_work", "Una empresa reemplaza a 50 cajeros por máquinas de autocobro. ¿Qué debería hacerse?", listOf(
            StealthOption("q_robot_1", "Cobrarle un impuesto a cada robot para financiar un ingreso universal", IdeologyAlignment.LEFT_WING),
            StealthOption("q_robot_2", "Dejar que la empresa sea más eficiente y abaratar los productos", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_robot_3", "Aprender a reparar máquinas de autocobro por si acaso", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_empty_apartment", "Tienes un segundo apartamento heredado que llevas dos años sin usar. ¿Cuál es el mayor riesgo?", listOf(
            StealthOption("q_apt_1", "Que no esté cumpliendo una función social mientras falta vivienda", IdeologyAlignment.LEFT_WING),
            StealthOption("q_apt_2", "Que un inquilino deje de pagar y la ley tarde años en desalojarlo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_apt_3", "Que se rompa una tubería y tener que pagarle la humedad al vecino", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_water_bottle", "Si tuvieras que elegir un proyecto para mejorar un barrio sin agua potable, ¿cuál escoges?", listOf(
            StealthOption("q_water_1", "Una empresa pública nacional de aguas con tarifas subsidiadas", IdeologyAlignment.LEFT_WING),
            StealthOption("q_water_2", "Concesionar el servicio a empresas privadas que compitan por calidad", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_water_3", "Comprar un tanque de agua grande y una bomba eléctrica", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_superhero_villain", "En una película de superhéroes, el villano quiere destruir el sistema financiero actual para empezar de cero. ¿Qué piensas?", listOf(
            StealthOption("q_hero_1", "Tiene un buen punto, aunque sus métodos son un poco exagerados", IdeologyAlignment.LEFT_WING),
            StealthOption("q_hero_2", "Es un peligroso resentido que destruirá los ahorros de la gente trabajadora", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_hero_3", "Solo vine a ver explosiones y comer cotufas/palomitas", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_airline_seat", "En un avión, los asientos de primera clase tienen champán y cama, mientras atrás vas apretado. ¿Qué te genera?", listOf(
            StealthOption("q_plane_1", "Incomodidad al ver tanta desigualdad separada por una cortina", IdeologyAlignment.LEFT_WING),
            StealthOption("q_plane_2", "Motivación para trabajar más duro y poder pagar ese boleto algún día", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_plane_3", "Agradecimiento porque los de adelante subsidian que mi boleto sea más barato", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_startup_failure", "Un emprendedor abre un restaurante, invierte todos sus ahorros y quiebra a los seis meses. ¿Qué opinas?", listOf(
            StealthOption("q_startup_1", "El Estado debería rescatar los empleos perdidos y darle un subsidio", IdeologyAlignment.LEFT_WING),
            StealthOption("q_startup_2", "Es parte del aprendizaje del mercado; el riesgo siempre va con la ganancia", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_startup_3", "Probablemente la comida no estaba tan buena o el local quedaba lejos", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_public_park", "El parque central de tu ciudad está descuidado y lleno de basura. ¿Cómo se arregla?", listOf(
            StealthOption("q_park_1", "Aumentando el presupuesto municipal y contratando más personal público", IdeologyAlignment.LEFT_WING),
            StealthOption("q_park_2", "Permitiendo que marcas privadas lo patrocinen y pongan cafés a cambio de mantenerlo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_park_3", "Dejando de ir a ese parque y buscando otro más limpio", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_vacation_destination", "Si te regalan un viaje todo incluido por una semana, ¿qué destino te llama más la atención?", listOf(
            StealthOption("q_vac_1", "Un recorrido histórico por museos de la revolución y arquitectura estatal", IdeologyAlignment.LEFT_WING),
            StealthOption("q_vac_2", "Un resort de lujo con campo de golf y compras libres de impuestos", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_vac_3", "Una cabaña en la montaña donde no haya señal de teléfono", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_salary_raise", "Una fábrica tiene ganancias récord este año. ¿Qué debería hacer la directiva con ese dinero?", listOf(
            StealthOption("q_salary_1", "Repartirlo obligatoriamente entre todos los obreros por decreto", IdeologyAlignment.LEFT_WING),
            StealthOption("q_salary_2", "Reinvertirlo en maquinaria nueva o repartir dividendos a los accionistas", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_salary_3", "Hacer una fiesta de fin de año con barra libre y rifar un televisor", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_tipping_culture", "En un restaurante te sugieren dejar 20% de propina en la pantalla de pago. ¿Cuál es tu reacción?", listOf(
            StealthOption("q_tip_1", "El dueño debería pagar sueldos dignos por ley sin depender de la caridad", IdeologyAlignment.LEFT_WING),
            StealthOption("q_tip_2", "Dejo 20% si el servicio fue excelente y 0% si me atendieron mal", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_tip_3", "Marco 'Personalizado' y dejo un número redondo para no hacer cuentas", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_streaming_password", "Una plataforma de streaming bloquea las cuentas compartidas entre distintas casas. ¿Qué piensas?", listOf(
            StealthOption("q_stream_1", "Es un abuso corporativo contra el derecho al acceso cultural", IdeologyAlignment.LEFT_WING),
            StealthOption("q_stream_2", "Están en su derecho; si quieres el servicio, paga tu suscripción", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_stream_3", "Volver a descargar películas por métodos alternativos", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_garden_tomatoes", "Plantas tomates en tu patio y te salen tantos que no puedes comértelos todos. ¿Qué haces?", listOf(
            StealthOption("q_tomato_1", "Organizar una cooperativa vecinal para distribuir la cosecha", IdeologyAlignment.LEFT_WING),
            StealthOption("q_tomato_2", "Poner un letrero en la puerta y venderlos más baratos que el supermercado", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_tomato_3", "Hacer salsa para todo el año y congelarla", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_inheritance_tax", "Un vecino trabajó toda su vida para dejarle dos casas a sus hijos. ¿Qué opinas de las herencias?", listOf(
            StealthOption("q_inherit_1", "Deberían pagar un impuesto alto para que todos partan en igualdad de condiciones", IdeologyAlignment.LEFT_WING),
            StealthOption("q_inherit_2", "Ese dinero ya pagó impuestos cuando se ganó; quitárselo es un robo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_inherit_3", "Ojalá yo tuviera un pariente así de trabajador", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_concert_tickets", "Se agotan las entradas de tu artista favorito en 5 minutos y aparecen en reventa al doble de precio. ¿Cuál es tu postura?", listOf(
            StealthOption("q_concert_1", "El Estado debe intervenir, anular la reventa y fijar precios populares", IdeologyAlignment.LEFT_WING),
            StealthOption("q_concert_2", "La reventa demuestra que el precio inicial estaba muy barato para la demanda", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_concert_3", "Ver los videos del concierto al día siguiente en redes sociales", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_golden_goose", "Si tuvieras la gallina de los huevos de oro, ¿cuál sería tu estrategia de manejo?", listOf(
            StealthOption("q_goose_1", "Declararla patrimonio nacional para que los huevos sean de todos", IdeologyAlignment.LEFT_WING),
            StealthOption("q_goose_2", "Protegerla con seguridad privada, alimentarla bien y vender los huevos", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_goose_3", "No decirle a nadie que tengo esa gallina", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_office_coffee", "En la oficina siempre se acaba el café porque nadie quiere comprar el repuesto. ¿Cómo se resuelve?", listOf(
            StealthOption("q_office_1", "Creando un comité de bienestar laboral con cuota obligatoria mensual", IdeologyAlignment.LEFT_WING),
            StealthOption("q_office_2", "Poniendo una máquina expendedora donde cada quien pague su taza", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_office_3", "Escondiendo mi propio frasco de café en el cajón del escritorio", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_electric_cars", "Para reducir la contaminación en la ciudad, ¿qué medida prefieres?", listOf(
            StealthOption("q_car_1", "Prohibir los autos a gasolina y dar bonos estatales para autos eléctricos", IdeologyAlignment.LEFT_WING),
            StealthOption("q_car_2", "Dejar que la tecnología abarate las baterías sin gastar dinero de los impuestos", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_car_3", "Seguir usando mi carro viejo hasta que deje de encender", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_time_machine", "Tienes una máquina del tiempo por 10 minutos para viajar al pasado. ¿A dónde vas?", listOf(
            StealthOption("q_time_1", "A la Comuna de París o a presenciar una gran revolución obrera", IdeologyAlignment.LEFT_WING),
            StealthOption("q_time_2", "A 2010 para comprar Bitcoin a centavos de dólar", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_time_3", "A ayer por la noche para ver los números de la lotería de hoy", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_university_tuition", "Un joven quiere estudiar una carrera con muy poca salida laboral. ¿Quién debe financiarla?", listOf(
            StealthOption("q_uni_1", "La educación es un derecho universal: debe ser 100% gratuita para todos", IdeologyAlignment.LEFT_WING),
            StealthOption("q_uni_2", "Él mismo o mediante un crédito que pague cuando consiga empleo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_uni_3", "Que estudie eso de hobby y aprenda programación por internet", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_bakery_line", "Llegas a una fila enorme para comprar un producto escaso. ¿Qué te parece lo más ordenado?", listOf(
            StealthOption("q_line_1", "Racionar a una unidad por persona con cédula para que alcance para todos", IdeologyAlignment.LEFT_WING),
            StealthOption("q_line_2", "Que compre todo lo que quiera el que llegó primero y pueda pagarlo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_line_3", "Darme la vuelta e irme a comprar otra cosa donde no haya fila", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_home_repair", "Se rompe la cerradura de tu casa y el cerrajero cobra $80 por abrirla en 30 segundos. ¿Qué piensas?", listOf(
            StealthOption("q_lock_1", "Es un cobro desproporcionado por apenas medio minuto de trabajo", IdeologyAlignment.LEFT_WING),
            StealthOption("q_lock_2", "No cobró por los 30 segundos, cobró por los años que tardó en aprender a hacerlo", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_lock_3", "Dejar una copia de la llave escondida en una maceta para la próxima", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_gold_mine", "Descubren un yacimiento de minerales valiosos debajo de un pueblo. ¿Qué debería ocurrir?", listOf(
            StealthOption("q_mine_1", "Nacionalizarlo inmediatamente para que la riqueza sea soberana", IdeologyAlignment.LEFT_WING),
            StealthOption("q_mine_2", "Subastar los derechos de explotación al mejor postor internacional", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_mine_3", "Vender mi casa del pueblo bien cara antes de que empiecen las excavaciones", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_football_club", "El equipo de fútbol de tu ciudad está en bancarrota y va a desaparecer. ¿Qué debe hacerse?", listOf(
            StealthOption("q_club_1", "Que la alcaldía lo rescate con fondos públicos porque es patrimonio del pueblo", IdeologyAlignment.LEFT_WING),
            StealthOption("q_club_2", "Que lo compre un jeque o un grupo empresarial y lo sanee", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_club_3", "Empezar a apoyar a otro equipo que sí gane partidos", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_currency_design", "Si tuvieras que diseñar el billete de mayor denominación del país, ¿qué pondrías en el centro?", listOf(
            StealthOption("q_curr_1", "Un mural de trabajadores campesinos e industriales rompiendo cadenas", IdeologyAlignment.LEFT_WING),
            StealthOption("q_curr_2", "Un monumento a la propiedad privada, el comercio y la libertad individual", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_curr_3", "Un animal simpático de la fauna local para evitar polémicas", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_wifi_neighbor", "Tu vecino dejó su red Wi-Fi sin contraseña y tu internet está fallando. ¿Qué haces?", listOf(
            StealthOption("q_wifi_1", "Conectarme sin culpa: el espectro electromagnético es un bien común", IdeologyAlignment.LEFT_WING),
            StealthOption("q_wifi_2", "Usar los datos de mi teléfono; cada quien paga su propio ancho de banda", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_wifi_3", "Conectarme solo para mandar un mensaje y avisarle que le ponga clave", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_board_game_bank", "Cuando juegas juegos de mesa con dinero ficticio, ¿qué rol prefieres asumir?", listOf(
            StealthOption("q_bank_1", "El regulador que vigila que nadie acumule demasiadas propiedades", IdeologyAlignment.LEFT_WING),
            StealthOption("q_bank_2", "El banquero que cobra intereses y negocia hipotecas", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_bank_3", "El que lee las instrucciones para que nadie haga trampa", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_luxury_watch", "Ves a alguien usando un reloj que cuesta lo mismo que un apartamento pequeño. ¿Qué te pasa por la cabeza?", listOf(
            StealthOption("q_watch_1", "Que ese lujo solo existe gracias a la plusvalía extraída a otros", IdeologyAlignment.LEFT_WING),
            StealthOption("q_watch_2", "Que la relojería de alta gama genera empleos especializados y arte", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_watch_3", "Que da exactamente la misma hora que mi teléfono", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        )),
        StealthQuestion("q_emergency_savings", "Para asegurar tu tranquilidad financiera en la vejez, ¿en qué confías más?", listOf(
            StealthOption("q_pension_1", "En un sistema solidario de pensiones garantizado por el Estado", IdeologyAlignment.LEFT_WING),
            StealthOption("q_pension_2", "En mi propio portafolio de inversiones privadas y ahorros personales", IdeologyAlignment.RIGHT_WING),
            StealthOption("q_pension_3", "En tener buena salud y llevarme bien con mis hijos", IdeologyAlignment.NEUTRAL_PRAGMATIC)
        ))
    )
}
