package elearning.catalog

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

// el contrato público del catálogo (docs/api/lms.md). nombres en inglés; valores de enumeración tal como el modelo.
// solo lo que se puede publicar: nunca un usuario_id, un correo ni un borrador

data class CategoryRef(
    val slug: String,
    val name: String,
)

data class WorkloadSummary(
    val totalHours: BigDecimal,
    val contactHours: BigDecimal,
    val autonomousHours: BigDecimal,
)

data class WeeklyHoursView(
    val theory: BigDecimal,
    val practice: BigDecimal,
    val supervised: BigDecimal,
    val autonomous: BigDecimal,
)

data class WorkloadView(
    val weeks: Int,
    val weekly: WeeklyHoursView,
    val theoryHours: BigDecimal,
    val practiceHours: BigDecimal,
    val supervisedHours: BigDecimal,
    val autonomousHours: BigDecimal,
    val contactHours: BigDecimal,
    val directedHours: BigDecimal,
    val totalHours: BigDecimal,
)

data class CreditProposalView(
    val system: String,
    val policyId: String,
    val policyVersion: String,
    val method: String,
    val parameters: Map<String, String>,
    val source: String,
    val totalHours: BigDecimal,
    val calculated: BigDecimal,
    val proposed: BigDecimal,
    val warnings: List<String>,
    val status: String,
)

// el acto que respalda los créditos aprobados: qué órgano, con qué documento y con qué política (ADR-0035). quién lo
// registró no se publica
data class CreditApprovalSummary(
    val credits: BigDecimal,
    val policyId: String?,
    val policyVersion: String?,
    val approvingBody: String,
    val documentReference: String,
    val documentDate: LocalDate?,
    val approvedAt: Instant?,
)

data class CreditsView(
    val system: String?,
    // solo con una aprobación vigente; null: los créditos son propuestos, no oficiales
    val approved: BigDecimal?,
    val proposal: CreditProposalView?,
    val approval: CreditApprovalSummary? = null,
)

data class VersionView(
    val number: Int,
    val publishedAt: Instant?,
)

data class LessonView(
    val order: Int,
    val title: String,
    val type: String,
    val durationMinutes: Int?,
    val summary: String?,
    val source: String?,
)

data class UnitView(
    val order: Int,
    val title: String,
    val description: String?,
    val objectives: List<String>,
    val estimatedHours: BigDecimal?,
    val lessons: List<LessonView>,
)

data class OfferingTeacher(
    val name: String,
    val professionalTitle: String?,
    val role: String,
)

// el estado de la matrícula de una edición hoy (RF-CAT-09): abierta, cerrada (fuera de estado o de ventana) o completa
// (abierta por calendario, pero sin plazas)
enum class EnrollmentStatus {
    OPEN,
    CLOSED,
    FULL,
}

data class OfferingView(
    val code: String,
    val status: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val timeZone: String,
    val enrollmentFrom: LocalDate?,
    val enrollmentUntil: LocalDate?,
    val enrollmentOpen: Boolean,
    val capacity: Int?,
    val schedule: String?,
    val teachers: List<OfferingTeacher>,
    // cupo agotado cuando se proyectó (lms.ocupacion_edicion): un sí o un no, nunca cuántos ni quiénes. los valores por
    // defecto leen las filas proyectadas antes de que existieran
    val full: Boolean = false,
    // lo decide la lectura, como enrollmentOpen (OfferingCalendar)
    val enrollmentStatus: EnrollmentStatus = EnrollmentStatus.CLOSED,
)

// una clave del vocabulario conocimiento_previo que declara la versión publicada (RF-CAT-08, ADR-0028), con su nombre
data class KnowledgeTag(
    val key: String,
    val name: String,
)

data class TeacherView(
    val name: String,
    val professionalTitle: String?,
    val bio: String?,
    val specialties: String?,
    // el agregado de sus valoraciones, solo si lo consiente y con muestra suficiente (ADR-0038 §12); si no, null
    val ratings: TeacherRatings? = null,
)

// el agregado público de un docente: media y n por dimensión, con el criterio que lo explica (RF-REP-06)
data class TeacherRatings(
    val criterion: String,
    val criterionVersion: String,
    val dimensions: List<PublicRating>,
)

data class PublicRating(
    val key: String,
    val name: String?,
    val mean: BigDecimal,
    val n: Int,
)

data class CourseDetail(
    val slug: String,
    val code: String,
    val title: String,
    val summary: String?,
    val language: String,
    val level: String,
    val modality: String,
    val category: CategoryRef?,
    val weeks: Int,
    val illustrative: Boolean,
    val prerequisiteKnowledge: String?,
    val version: VersionView,
    val objectives: List<String>,
    val learningOutcomes: List<String>,
    val requirements: String?,
    val assessment: String?,
    val certification: String?,
    val sources: List<String>,
    val workload: WorkloadView,
    val credits: CreditsView,
    val units: List<UnitView>,
    val offerings: List<OfferingView>,
    val teachers: List<TeacherView>,
    // las claves estructuradas, junto al texto libre prerequisiteKnowledge. vacío lee las filas proyectadas antes (ADR-0028)
    val prerequisiteKnowledgeTags: List<KnowledgeTag> = emptyList(),
    // destacado en la portada pública (ADR-0046). false lee las filas proyectadas antes
    val featured: Boolean = false,
)

data class NextOffering(
    val code: String,
    val status: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val timeZone: String,
    val enrollmentOpen: Boolean,
    val enrollmentStatus: EnrollmentStatus,
)

data class CourseSummary(
    val slug: String,
    val code: String,
    val title: String,
    val summary: String?,
    val language: String,
    val level: String,
    val modality: String,
    val category: CategoryRef?,
    val weeks: Int,
    val workload: WorkloadSummary,
    val nextOffering: NextOffering?,
    val illustrative: Boolean,
    val featured: Boolean = false,
)

data class CategoryFacet(
    val slug: String,
    val name: String,
    val count: Long,
    // categoria.orden: las facetas ya vienen en este orden (ADR-0047); null = sin orden, al final
    val order: Int? = null,
)

data class KnowledgeFacet(
    val key: String,
    val name: String,
    val count: Long,
)

data class Facets(
    val categories: List<CategoryFacet>,
    val prerequisiteKnowledge: List<KnowledgeFacet>,
)

data class CoursePage(
    val content: List<CourseSummary>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val facets: Facets,
)
