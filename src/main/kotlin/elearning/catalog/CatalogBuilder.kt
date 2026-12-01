package elearning.catalog

import elearning.course.CreditPolicyRecords
import elearning.course.PrerequisiteKnowledge
import elearning.course.PrerequisiteKnowledgeGuard
import elearning.course.VersionWorkload
import elearning.workload.Workload
import tools.jackson.databind.json.JsonMapper
import wasichai.core.data.RecordResponse
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// lo que se lee de Wasichai para armar el catálogo: los registros de los nueve objetos de model/model.json
data class CatalogRecords(
    val categories: List<RecordResponse>,
    val courses: List<RecordResponse>,
    val versions: List<RecordResponse>,
    val units: List<RecordResponse>,
    val lessons: List<RecordResponse>,
    val offerings: List<RecordResponse>,
    val profiles: List<RecordResponse>,
    val assignments: List<RecordResponse>,
    // matriculados por edición (id → número), de lms.ocupacion_edicion: solo para saber si está completa
    val occupancy: Map<String, Int> = emptyMap(),
    // el vocabulario conocimiento_previo: el nombre de cada clave que declara una versión (ADR-0028)
    val knowledge: List<RecordResponse> = emptyList(),
    // aprobacion_creditos: la última fila de cada versión dice si sus créditos están aprobados (ADR-0035)
    val approvals: List<RecordResponse> = emptyList(),
    // politica_credito: la versión de política a la que está ligada cada versión de curso (ADR-0036)
    val policies: List<RecordResponse> = emptyList(),
    // los indicadores congelados de las asignaciones docentes (lms.indicador_valoracion) y las dimensiones, para el agregado
    // público de un perfil que lo consiente (ADR-0038 §12)
    val teacherRatings: List<TeacherRating> = emptyList(),
    val dimensions: List<RecordResponse> = emptyList(),
    // la muestra mínima de un indicador (lms.reputation.min-sample, con su piso); sin ella no se publica nada
    val ratingSample: Int = Int.MAX_VALUE,
    // curso_destacado: los cursos del banner de la portada, con su orden (ADR-0046)
    val featured: List<RecordResponse> = emptyList(),
)

// una cifra congelada de una asignación docente: dimensión, n y media
data class TeacherRating(
    val assignment: String,
    val dimension: String,
    val n: Int,
    val mean: BigDecimal,
)

// un curso listo para la proyección: la ficha completa y las columnas por las que se filtra y ordena
data class PublishedCourse(
    val detail: CourseDetail,
    // inicios y fines de las ediciones vigentes (no canceladas ni finalizadas), alineados: «desde» y «próximos»
    val startDates: List<LocalDate>,
    val endDates: List<LocalDate> = emptyList(),
    // el orden en el banner de la portada; null = no destacado (ADR-0046). va en su columna, no en la ficha
    val featuredOrder: Int? = null,
    // el orden de su categoría (categoria.orden), para listar por colección (ADR-0047); null = sin categoría o sin orden
    val categoryOrder: Int? = null,
) {
    fun json(): String = MAPPER.writeValueAsString(detail)

    // los órdenes no están en la ficha: entran en el hash para que cambiarlos también se proyecte
    val hash: String by lazy {
        MessageDigest
            .getInstance("SHA-256")
            .digest((json() + "|" + featuredOrder + "|" + categoryOrder).toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    companion object {
        internal val MAPPER: JsonMapper = JsonMapper.builder().findAndAddModules().build()
    }
}

// arma las fichas públicas a partir de los registros. puro: sin base de datos ni sesión, por eso se prueba solo.
// entra únicamente la última versión PUBLICADA de cada curso; un curso sin versión publicada no existe para el catálogo
class CatalogBuilder {
    // un curso que no se puede publicar (datos fuera de rango, slug que la ruta rechazaría) se deja fuera y se informa
    // por onReject: un registro malo no puede dejar sin refrescar el catálogo entero
    fun build(
        records: CatalogRecords,
        onReject: (course: String, problem: Throwable) -> Unit = { _, _ -> },
    ): List<PublishedCourse> {
        val categories = records.categories.associateBy { it.id }
        // solo los perfiles con consentimiento (#66): privado por defecto, como pide la especificación
        val profiles = records.profiles.filter { it.bool("perfil_publico") == true }.associateBy { it.id }
        val lessonsByUnit = records.lessons.groupBy { it.ref("unidad") }
        val unitsByVersion = records.units.groupBy { it.ref("version_curso") }
        val offeringsByVersion = records.offerings.groupBy { it.ref("version_curso") }
        val teachersByOffering = records.assignments.groupBy { it.ref("edicion_curso") }
        val knowledge = records.knowledge.mapNotNull { k -> k.text("clave")?.let { it to (k.text("nombre") ?: it) } }.toMap()
        // la vigente: la última de cada versión si es una aprobación; tras una revocación, ninguna
        val policies = records.policies.associateBy { it.id }
        val ratings = publicRatings(records, profiles)
        // varias marcas del mismo curso: cuenta la de menor orden
        val featured =
            records.featured
                .groupBy { it.ref("curso") }
                .mapValues { (_, marks) -> marks.minOf { it.int("orden") ?: 0 } }
        val approvals =
            records.approvals
                .groupBy { it.ref("version_curso") }
                .mapValues { (_, rows) -> rows.maxWith(compareBy({ it.instant("aprobada_en") }, { it.createdAt })) }
                .filterValues { it.text("tipo") == APPROVAL }
        val published =
            records.versions
                .filter { it.text("estado") == PUBLISHED }
                .groupBy { it.ref("curso") }
                .mapValues { (_, versions) -> versions.maxBy { it.int("numero") ?: 0 } }

        return records.courses
            .sortedBy { it.id }
            .mapNotNull { course ->
                val version = published[course.id] ?: return@mapNotNull null
                try {
                    course(
                        course,
                        version,
                        categories,
                        profiles,
                        lessonsByUnit,
                        unitsByVersion,
                        offeringsByVersion,
                        teachersByOffering,
                        records.occupancy,
                        knowledge,
                        approvals[version.id],
                        policies,
                        ratings,
                    ).let { featured[course.id]?.let { order -> it.copy(detail = it.detail.copy(featured = true), featuredOrder = order) } ?: it }
                } catch (e: IllegalArgumentException) {
                    onReject(course.text("codigo") ?: course.id, e)
                    null
                } catch (e: IllegalStateException) {
                    onReject(course.text("codigo") ?: course.id, e)
                    null
                } catch (e: NullPointerException) {
                    onReject(course.text("codigo") ?: course.id, e)
                    null
                } catch (e: java.time.DateTimeException) {
                    onReject(course.text("codigo") ?: course.id, e)
                    null
                }
            }
    }

    // el agregado público de cada perfil (ADR-0038 §12): solo con perfil_publico y valoraciones_publicas, y de cada dimensión
    // solo las cifras congeladas con muestra suficiente, sumadas entre sus ediciones (media ponderada por n). sin ninguna,
    // nada. cada cifra enlaza el criterio con que se calculó
    private fun publicRatings(
        records: CatalogRecords,
        profiles: Map<String, RecordResponse>,
    ): Map<String, TeacherRatings> {
        val consenting =
            profiles.values
                .filter { it.bool("valoraciones_publicas") == true }
                .map { it.id }
                .toSet()
        if (consenting.isEmpty()) return emptyMap()
        val profileOf = records.assignments.mapNotNull { a -> a.ref("perfil_docente")?.takeIf { it in consenting }?.let { a.id to it } }.toMap()
        val names = records.dimensions.mapNotNull { d -> d.text("clave")?.let { it to (d.text("nombre") ?: it) } }.toMap()
        return records.teacherRatings
            .filter { it.n >= records.ratingSample && it.assignment in profileOf }
            .groupBy { profileOf.getValue(it.assignment) }
            .mapValues { (_, rows) ->
                TeacherRatings(
                    criterion = RATING_CRITERION,
                    criterionVersion = RATING_CRITERION_VERSION,
                    dimensions =
                        rows
                            .groupBy { it.dimension }
                            .map { (key, figures) ->
                                val n = figures.sumOf { it.n }
                                val total = figures.fold(BigDecimal.ZERO) { sum, it -> sum + it.mean * BigDecimal(it.n) }
                                PublicRating(key, names[key], total.divide(BigDecimal(n), 2, RoundingMode.HALF_UP), n)
                            }.sortedBy { it.key },
                )
            }
    }

    private fun course(
        course: RecordResponse,
        version: RecordResponse,
        categories: Map<String, RecordResponse>,
        profiles: Map<String, RecordResponse>,
        lessonsByUnit: Map<String?, List<RecordResponse>>,
        unitsByVersion: Map<String?, List<RecordResponse>>,
        offeringsByVersion: Map<String?, List<RecordResponse>>,
        teachersByOffering: Map<String?, List<RecordResponse>>,
        occupancy: Map<String, Int>,
        knowledge: Map<String, String>,
        approval: RecordResponse?,
        policies: Map<String, RecordResponse>,
        ratings: Map<String, TeacherRatings>,
    ): PublishedCourse {
        val slug = requireNotNull(course.text("slug")) { "course without slug" }
        require(PUBLIC_SLUG.matches(slug)) { "slug '$slug' is not a public slug" }
        val current =
            offeringsByVersion[version.id]
                .orEmpty()
                .filter { it.text("estado") in CURRENT_OFFERINGS }
                .map { it to offering(it, teachersByOffering[it.id].orEmpty(), profiles, occupancy[it.id] ?: 0) }
                .sortedWith(compareBy({ it.second.startDate }, { it.second.code }))
        val offerings = current.map { it.second }
        val units =
            unitsByVersion[version.id]
                .orEmpty()
                .sortedWith(compareBy({ it.int("orden") ?: 0 }, { it.id }))
                .map { unit(it, lessonsByUnit[it.id].orEmpty()) }
        val teachers =
            current
                .flatMap { (record, _) -> teachersByOffering[record.id].orEmpty() }
                .mapNotNull { profiles[it.ref("perfil_docente")] }
                .distinctBy { it.id }
                .map {
                    TeacherView(
                        it.text("nombre_publico") ?: "",
                        it.text("titulo_profesional"),
                        it.text("biografia"),
                        it.text("especialidades"),
                        ratings[it.id],
                    )
                }.sortedBy { it.name }
        val workload = VersionWorkload.of(version.attributes)
        val category = course.ref("categoria")?.let { categories[it] }
        return PublishedCourse(
            categoryOrder = category?.int("orden"),
            detail =
                CourseDetail(
                    slug = slug,
                    code = requireNotNull(course.text("codigo")) { "course without code" },
                    title = requireNotNull(course.text("titulo")) { "course without title" },
                    summary = course.text("resumen"),
                    language = course.text("idioma") ?: "es",
                    level = course.text("nivel") ?: "INICIAL",
                    modality = requireNotNull(version.text("modalidad")) { "version without modality" },
                    category = category?.let { CategoryRef(it.text("slug")!!, it.text("nombre")!!) },
                    weeks = workload.weeks,
                    illustrative = version.bool("contenido_ilustrativo") ?: true,
                    prerequisiteKnowledge = course.text("conocimientos_previos"),
                    version = VersionView(version.int("numero") ?: 0, version.instant("publicada_en")),
                    objectives = version.lines("objetivos"),
                    learningOutcomes = version.lines("resultados_aprendizaje"),
                    requirements = version.text("requisitos"),
                    assessment = version.text("sistema_evaluacion"),
                    certification = version.text("certificacion"),
                    sources = version.lines("fuentes"),
                    workload = workloadView(workload),
                    credits = credits(version, workload, approval, policies),
                    units = units,
                    offerings = offerings,
                    teachers = teachers,
                    // lo que declaró la versión publicada, que no cambia; una clave sin registro en el vocabulario lleva su clave
                    prerequisiteKnowledgeTags = PrerequisiteKnowledge.keys(version.text(KNOWLEDGE_KEYS)).map { KnowledgeTag(it, knowledge[it] ?: it) },
                ),
            startDates = offerings.map { it.startDate },
            endDates = offerings.map { it.endDate },
        )
    }

    private fun workloadView(w: Workload) =
        WorkloadView(
            weeks = w.weeks,
            weekly = WeeklyHoursView(w.weekly.theory.plain(), w.weekly.practice.plain(), w.weekly.supervised.plain(), w.weekly.autonomous.plain()),
            theoryHours = w.theoryHours.plain(),
            practiceHours = w.practiceHours.plain(),
            supervisedHours = w.supervisedHours.plain(),
            autonomousHours = w.autonomousHours.plain(),
            contactHours = w.contactHours.plain(),
            directedHours = w.directedHours.plain(),
            totalHours = w.totalHours.plain(),
        )

    // un solo sistema por versión: no se mezclan sistemas ni se convierte uno en otro (ADR-0007). propone la versión de
    // política ligada o, sin ella, la de referencia del sistema (ADR-0036); ligada a otro sistema, no propone. «aprobados»
    // solo con una aprobación vigente, con su órgano, su documento y su política (ADR-0035); si no, propuestos, no oficiales
    private fun credits(
        version: RecordResponse,
        workload: Workload,
        approval: RecordResponse?,
        policies: Map<String, RecordResponse>,
    ): CreditsView {
        val system = CreditPolicyRecords.system(version.text("sistema_credito")) ?: return CreditsView(system = null, approved = null, proposal = null)
        val bound = version.ref(CreditPolicyRecords.POLICY)
        val policy =
            if (bound != null && bound !in policies) {
                null
            } else {
                CreditPolicyRecords.forVersion(version.attributes, bound?.let { policies.getValue(it).attributes })
            }
        val proposal = policy?.propose(workload)
        val approved = approval?.decimal("creditos_aprobados")?.plain()
        return CreditsView(
            system = system.name,
            approved = approved,
            approval =
                if (approval != null && approved != null) {
                    CreditApprovalSummary(
                        credits = approved,
                        policyId = approval.text("politica_id"),
                        policyVersion = approval.text("politica_version"),
                        approvingBody = approval.text("organo") ?: "",
                        documentReference = approval.text("documento_referencia") ?: "",
                        documentDate = approval.date("documento_fecha"),
                        approvedAt = approval.instant("aprobada_en"),
                    )
                } else {
                    null
                },
            proposal =
                proposal?.let {
                    CreditProposalView(
                        system = it.system.name,
                        policyId = it.policyId,
                        policyVersion = it.policyVersion,
                        method = it.method,
                        parameters = it.parameters,
                        source = it.source,
                        totalHours = it.totalHours.plain(),
                        calculated = it.calculated.plain(),
                        proposed = it.proposed.plain(),
                        warnings = it.warnings,
                        status = it.status.name,
                    )
                },
        )
    }

    private fun unit(
        unit: RecordResponse,
        lessons: List<RecordResponse>,
    ) = UnitView(
        order = unit.int("orden") ?: 0,
        title = unit.text("titulo") ?: "",
        description = unit.text("descripcion"),
        objectives = unit.lines("objetivos"),
        estimatedHours = unit.decimal("horas_estimadas")?.plain(),
        lessons =
            lessons.sortedWith(compareBy({ it.int("orden") ?: 0 }, { it.id })).map {
                LessonView(
                    order = it.int("orden") ?: 0,
                    title = it.text("titulo") ?: "",
                    type = it.text("tipo") ?: "LECTURA",
                    durationMinutes = it.int("duracion_minutos"),
                    summary = it.text("resumen"),
                    source = it.text("referencia_fuente"),
                )
            },
    )

    private fun offering(
        offering: RecordResponse,
        assignments: List<RecordResponse>,
        profiles: Map<String, RecordResponse>,
        taken: Int,
    ): OfferingView {
        val capacity = offering.int("capacidad")
        val zone = offering.text("zona_horaria")?.takeIf { runCatching { ZoneId.of(it) }.isSuccess } ?: DEFAULT_ZONE
        return OfferingView(
            code = requireNotNull(offering.text("codigo")) { "offering without code" },
            status = requireNotNull(offering.text("estado")) { "offering without state" },
            startDate = requireNotNull(offering.date("fecha_inicio")) { "offering without start" },
            endDate = requireNotNull(offering.date("fecha_fin")) { "offering without end" },
            timeZone = zone,
            enrollmentFrom = offering.date("inscripcion_desde"),
            enrollmentUntil = offering.date("inscripcion_hasta"),
            // depende del día: lo decide la lectura (CatalogClock), no la proyección
            enrollmentOpen = false,
            capacity = capacity,
            schedule = offering.text("calendario"),
            // sin capacidad no hay límite: nunca está completa
            full = capacity != null && taken >= capacity,
            teachers =
                assignments
                    .mapNotNull { a ->
                        profiles[a.ref("perfil_docente")]?.let {
                            OfferingTeacher(it.text("nombre_publico") ?: "", it.text("titulo_profesional"), a.text("rol_docente") ?: "TITULAR")
                        }
                    }.sortedWith(compareBy({ it.role }, { it.name })),
        )
    }

    companion object {
        const val PUBLISHED = "PUBLICADA"
        const val APPROVAL = "APROBACION"
        const val KNOWLEDGE_KEYS = PrerequisiteKnowledgeGuard.FIELD
        const val DEFAULT_ZONE = "America/Lima"

        // el criterio publicado de los indicadores de valoraciones (GET /api/lms/public/ratings/criterion, ADR-0038 §11)
        const val RATING_CRITERION = "/api/lms/public/ratings/criterion"
        const val RATING_CRITERION_VERSION = "media-simple@1"

        // lo que acepta la ruta GET /courses/{slug}: un curso con otro slug se listaría pero su ficha daría 404
        val PUBLIC_SLUG = Regex("^[a-z0-9][a-z0-9-]{0,99}$")
        val CURRENT_OFFERINGS = setOf("PROGRAMADA", "INSCRIPCION_ABIERTA", "EN_CURSO")
    }
}

// lectura tolerante de los atributos: Wasichai entrega números, fechas y textos según el tipo del campo
private fun RecordResponse.text(name: String): String? = attributes[name]?.toString()?.takeIf { it.isNotBlank() }

private fun RecordResponse.ref(name: String): String? = text(name)

private fun RecordResponse.int(name: String): Int? =
    when (val v = attributes[name]) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }

private fun RecordResponse.decimal(name: String): BigDecimal? =
    when (val v = attributes[name]) {
        is BigDecimal -> v
        is Number -> BigDecimal(v.toString())
        is String -> v.toBigDecimalOrNull()
        else -> null
    }

private fun RecordResponse.bool(name: String): Boolean? =
    when (val v = attributes[name]) {
        is Boolean -> v
        is String -> v.toBooleanStrictOrNull()
        else -> null
    }

private fun RecordResponse.date(name: String): LocalDate? =
    when (val v = attributes[name]) {
        is LocalDate -> v
        null -> null
        else -> LocalDate.parse(v.toString().take(10))
    }

private fun RecordResponse.instant(name: String): Instant? =
    when (val v = attributes[name]) {
        is Instant -> v
        null -> null
        else -> runCatching { Instant.parse(v.toString()) }.getOrNull()
    }

// un texto largo de «uno por línea» como lista, sin líneas vacías
private fun RecordResponse.lines(name: String): List<String> =
    text(name)
        ?.lines()
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()

// 72.00 se publica como 72, nunca como 7.2E+1
internal fun BigDecimal.plain(): BigDecimal = stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
